(function () {
    const $ = (id) => document.getElementById(id);
    const config = window.APP_CONFIG || {};
    const MAX_PREVIEW_FRAMES = 24;
    const CONFIDENCE_LEVEL = { HIGH: 92, MEDIUM: 62, LOW: 30, NONE: 6 };
    const CONFIDENCE_COLOR = { HIGH: 'var(--high)', MEDIUM: 'var(--medium)', LOW: 'var(--low)', NONE: 'var(--none)' };

    const form = $('upload-form');
    const input = $('video-input');
    const dropzone = $('dropzone');
    const submitBtn = $('submit-btn');
    const preview = $('video-preview');
    const langSelect = $('lang-select');

    // ---- Response language: last choice, else browser language, else English ---
    const LANG_KEY = 'geolens.lang';
    const available = Array.from(langSelect.options).map((o) => o.value);
    const browserLang = (navigator.language || 'en').slice(0, 2).toLowerCase();
    const savedLang = localStorage.getItem(LANG_KEY);
    langSelect.value = available.includes(savedLang) ? savedLang
        : available.includes(browserLang) ? browserLang : 'en';

    let mapsReady = false;
    let pendingLocation = null;
    let previewUrl = null;
    let timer = null;
    let lastCoords = null;
    let currentFile = null;
    let currentStep = 0;
    let lastResult = null;

    langSelect.addEventListener('change', () => {
        localStorage.setItem(LANG_KEY, langSelect.value);
        applyLanguage();
    });

    // ---- Translations --------------------------------------------------------
    /** Translated text for key, with {placeholders} filled in. Falls back to English. */
    function t(key, params = {}) {
        const dict = window.I18N || {};
        const value = (dict[langSelect.value] || {})[key] ?? (dict.en || {})[key] ?? key;
        return value.replace(/\{(\w+)\}/g, (m, name) => (name in params ? params[name] : m));
    }

    /** Re-translates the whole page, including texts already filled in by JavaScript. */
    function applyLanguage() {
        const lang = langSelect.value;
        document.documentElement.lang = lang;
        document.documentElement.dir = lang === 'ar' ? 'rtl' : 'ltr';
        document.title = t('title');
        const params = { n: config.frameInterval };
        document.querySelectorAll('[data-i18n]').forEach((el) => { el.textContent = t(el.dataset.i18n, params); });
        document.querySelectorAll('[data-i18n-html]').forEach((el) => { el.innerHTML = t(el.dataset.i18nHtml, params); });

        if (currentFile) showFileInfo();
        $('progress-label').textContent = t(STEP_LABELS[currentStep]);
        if (lastResult) render(lastResult.data, lastResult.file, false);
    }

    const STEP_LABELS = ['progUpload', 'progExtract', 'progAi'];

    // ---- Google Maps ---------------------------------------------------------
    window.onGoogleMapsLoaded = function () {
        mapsReady = true;
        if (pendingLocation) showMap(pendingLocation);
    };

    // ---- File selection / drag & drop ---------------------------------------
    input.addEventListener('change', () => onFileChosen(input.files[0]));

    ['dragenter', 'dragover'].forEach((type) => dropzone.addEventListener(type, (e) => {
        e.preventDefault();
        dropzone.classList.add('dragover');
    }));
    ['dragleave', 'drop'].forEach((type) => dropzone.addEventListener(type, () => dropzone.classList.remove('dragover')));
    dropzone.addEventListener('drop', (e) => {
        e.preventDefault();
        const file = e.dataTransfer.files[0];
        if (!file) return;
        const dt = new DataTransfer();
        dt.items.add(file);
        input.files = dt.files;
        onFileChosen(file);
    });

    function onFileChosen(file) {
        if (!file) return;
        hideError();
        if (previewUrl) URL.revokeObjectURL(previewUrl);
        previewUrl = URL.createObjectURL(file);
        currentFile = file;
        preview.src = previewUrl;
        preview.onloadedmetadata = showFileInfo;
        showFileInfo();
        $('preview-row').hidden = false;
    }

    function showFileInfo() {
        $('file-name').textContent = currentFile.name;
        let meta = formatBytes(currentFile.size);
        if (isFinite(preview.duration) && preview.duration > 0) {
            meta += ` · ${formatTime(preview.duration)} · ` +
                t('framesApprox', { n: Math.max(1, Math.ceil(preview.duration / config.frameInterval)) });
        }
        $('file-meta').textContent = meta;
        $('dz-title').textContent = t('dropTitleChange');
        $('dz-hint').textContent = t('dropHintChange');
    }

    // ---- Submit ---------------------------------------------------------------
    form.addEventListener('submit', async (event) => {
        event.preventDefault();
        const file = input.files[0];
        if (!file) return;

        setBusy(true);
        hideError();
        $('results').hidden = true;
        lastResult = null;

        const framesPromise = captureFrames(previewUrl).catch(() => []);
        const body = new FormData();
        body.append('file', file);

        try {
            const response = await fetch('/api/videos/analyze', {
                method: 'POST',
                body,
                headers: { 'Accept-Language': langSelect.value }
            });
            setStep(2);
            const data = await response.json().catch(() => ({}));
            if (!response.ok) throw new Error(data.error || t('requestFailed', { status: response.status }));
            lastResult = { data, file };
            render(data, file, true);
            renderFrames(await framesPromise);
        } catch (e) {
            showError(e instanceof TypeError ? t('serverUnreachable') : e.message);
        } finally {
            setBusy(false);
        }
    });

    function setBusy(busy) {
        $('progress').hidden = !busy;
        submitBtn.disabled = busy;
        input.disabled = busy;
        langSelect.disabled = busy;
        clearInterval(timer);
        if (!busy) return;

        const started = Date.now();
        setStep(0);
        // The server does extraction + AI in one request, so steps advance on a rough schedule.
        timer = setInterval(() => {
            const s = Math.floor((Date.now() - started) / 1000);
            $('elapsed').textContent = `${s}s`;
            if (s === 2) setStep(1);
            if (s === 6) setStep(2);
        }, 1000);
        $('elapsed').textContent = '0s';
    }

    function setStep(active) {
        currentStep = active;
        document.querySelectorAll('.step').forEach((el) => {
            const i = Number(el.dataset.step);
            el.classList.toggle('active', i === active);
            el.classList.toggle('done', i < active);
        });
        $('progress-label').textContent = t(STEP_LABELS[active]);
    }

    // ---- Render result -------------------------------------------------------
    /** firstTime=false is used when only the UI language changed: no animation, scroll or map reload. */
    function render(data, file, firstTime) {
        const a = data.analysis || {};
        const place = [a.possibleArea, a.city, a.country].filter(Boolean).join(', ');
        $('headline').textContent = place || t('notDetermined');
        text('r-description', a.locationDescription, '');

        const confidence = (a.confidence || 'NONE').toUpperCase();
        const badge = $('confidence');
        badge.textContent = t(CONFIDENCE_LEVEL[confidence] !== undefined ? confidence : 'NONE');
        badge.className = `badge ${confidence.toLowerCase()}`;
        if (firstTime) {
            const fill = $('meter-fill');
            fill.style.width = '0';
            fill.style.background = CONFIDENCE_COLOR[confidence] || CONFIDENCE_COLOR.NONE;
            requestAnimationFrame(() => requestAnimationFrame(() => {
                fill.style.width = `${CONFIDENCE_LEVEL[confidence] ?? 6}%`;
            }));
        }

        text('r-country', a.country);
        text('r-city', a.city);
        text('r-area', a.possibleArea);
        text('r-explanation', a.explanation, t('noExplanation'));

        const hasCoords = typeof a.latitude === 'number' && typeof a.longitude === 'number';
        lastCoords = hasCoords ? `${a.latitude.toFixed(6)}, ${a.longitude.toFixed(6)}` : null;
        $('r-coords').textContent = hasCoords ? `${a.latitude.toFixed(4)}, ${a.longitude.toFixed(4)}` : t('coordsNotReliable');
        $('copy-btn').hidden = !hasCoords;

        chips('e-architecture', a.architecturalCharacteristics);
        chips('e-signs', a.streetSigns);
        chips('e-business', a.businessNames);
        chips('e-landmarks', a.landmarks);
        chips('e-other', a.otherClues);
        chips('e-alternatives', a.alternativeLocations);

        const seconds = typeof data.processingMillis === 'number' ? (data.processingMillis / 1000).toFixed(1) : '?';
        $('r-meta').textContent = t('analysedIn', { file: file.name, s: seconds });

        $('results').hidden = false;
        const location = hasCoords ? { lat: a.latitude, lng: a.longitude, title: place, description: a.locationDescription } : null;
        if (firstTime) {
            renderMap(location);
            $('results').scrollIntoView({ behavior: 'smooth', block: 'start' });
        } else if (!(location && config.mapsEnabled)) {
            renderMap(location); // only the "no map" message needs translating
        }
    }

    $('copy-btn').addEventListener('click', async () => {
        if (!lastCoords) return;
        try {
            await navigator.clipboard.writeText(lastCoords);
            $('copy-btn').textContent = t('copied');
            setTimeout(() => { $('copy-btn').textContent = t('copy'); }, 1500);
        } catch { /* clipboard not available */ }
    });

    function renderMap(location) {
        const mapEl = $('map');
        const empty = $('map-empty');
        if (location && config.mapsEnabled) {
            empty.hidden = true;
            mapEl.hidden = false;
            if (mapsReady) showMap(location); else pendingLocation = location;
            return;
        }
        mapEl.hidden = true;
        empty.hidden = false;
        $('map-empty-text').textContent = location ? t('mapDisabled') : t('mapNoCoords');
    }

    async function showMap(location) {
        pendingLocation = null;
        const { Map, InfoWindow } = await google.maps.importLibrary('maps');
        const { AdvancedMarkerElement } = await google.maps.importLibrary('marker');
        const position = { lat: location.lat, lng: location.lng };
        const map = new Map($('map'), {
            center: position, zoom: 15, mapId: config.mapId, colorScheme: 'DARK',
            disableDefaultUI: true, zoomControl: true, fullscreenControl: true
        });
        const marker = new AdvancedMarkerElement({ map, position, title: location.title });
        const content = document.createElement('div');
        content.style.cssText = 'color:#111;max-width:240px;font:13px/1.4 Inter,sans-serif';
        const strong = document.createElement('strong');
        strong.textContent = location.title || t('predicted');
        const desc = document.createElement('div');
        desc.textContent = location.description || '';
        content.append(strong, desc);
        const info = new InfoWindow({ content });
        marker.addListener('click', () => info.open({ map, anchor: marker }));
        info.open({ map, anchor: marker });
    }

    // ---- Frame previews (captured in the browser) ----------------------------
    async function captureFrames(url) {
        if (!url) return [];
        const video = document.createElement('video');
        video.muted = true;
        video.preload = 'auto';
        video.src = url;
        await once(video, 'loadeddata');

        const interval = config.frameInterval || 2;
        let times = [];
        for (let t = 0; t < video.duration; t += interval) times.push(t);
        if (times.length > MAX_PREVIEW_FRAMES) {
            const step = (times.length - 1) / (MAX_PREVIEW_FRAMES - 1);
            times = Array.from({ length: MAX_PREVIEW_FRAMES }, (_, i) => times[Math.round(i * step)]);
        }

        const canvas = document.createElement('canvas');
        const width = Math.min(480, video.videoWidth || 480);
        canvas.width = width;
        canvas.height = Math.round(width * (video.videoHeight || 270) / (video.videoWidth || 480));
        const ctx = canvas.getContext('2d');

        const frames = [];
        for (const t of times) {
            video.currentTime = Math.min(t + 0.05, Math.max(0, video.duration - 0.05));
            await once(video, 'seeked');
            ctx.drawImage(video, 0, 0, canvas.width, canvas.height);
            frames.push({ t, src: canvas.toDataURL('image/jpeg', 0.8) });
        }
        video.removeAttribute('src');
        return frames;
    }

    function renderFrames(frames) {
        const container = $('frames');
        container.innerHTML = '';
        $('frames-card').hidden = !frames.length;
        frames.forEach((f) => {
            const figure = document.createElement('figure');
            const img = document.createElement('img');
            img.src = f.src;
            img.alt = formatTime(f.t);
            const caption = document.createElement('figcaption');
            caption.textContent = formatTime(f.t);
            figure.append(img, caption);
            figure.addEventListener('click', () => openLightbox(f.src));
            container.append(figure);
        });
    }

    function openLightbox(src) {
        const box = $('lightbox');
        box.querySelector('img').src = src;
        box.hidden = false;
    }
    $('lightbox').addEventListener('click', () => { $('lightbox').hidden = true; });
    document.addEventListener('keydown', (e) => { if (e.key === 'Escape') $('lightbox').hidden = true; });

    // ---- Helpers ---------------------------------------------------------------
    function once(target, type, timeoutMs = 8000) {
        return new Promise((resolve, reject) => {
            const t = setTimeout(() => reject(new Error(`${type} timeout`)), timeoutMs);
            target.addEventListener(type, () => { clearTimeout(t); resolve(); }, { once: true });
            target.addEventListener('error', () => { clearTimeout(t); reject(new Error('video error')); }, { once: true });
        });
    }

    function text(id, value, fallback = '—') {
        $(id).textContent = value || fallback;
    }

    function chips(id, items) {
        const box = $(id);
        box.innerHTML = '';
        const list = (items || []).filter(Boolean);
        if (!list.length) {
            const span = document.createElement('span');
            span.className = 'chip empty';
            span.textContent = t('noneFound');
            box.append(span);
            return;
        }
        list.forEach((item) => {
            const span = document.createElement('span');
            span.className = 'chip';
            span.textContent = item;
            box.append(span);
        });
    }

    function showError(message) {
        $('error').textContent = message;
        $('error').hidden = false;
    }

    function hideError() {
        $('error').hidden = true;
    }

    function formatTime(seconds) {
        if (!isFinite(seconds)) return '0:00';
        const m = Math.floor(seconds / 60);
        const s = Math.floor(seconds % 60);
        return `${m}:${String(s).padStart(2, '0')}`;
    }

    function formatBytes(bytes) {
        if (bytes < 1024 * 1024) return `${(bytes / 1024).toFixed(0)} KB`;
        return `${(bytes / 1024 / 1024).toFixed(1)} MB`;
    }

    applyLanguage();
})();
