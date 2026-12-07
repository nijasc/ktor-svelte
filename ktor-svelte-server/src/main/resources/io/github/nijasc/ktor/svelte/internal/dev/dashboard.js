const BASE = '/_ktor-svelte/dev';
const DEV_HEADER = { 'X-Ktor-Svelte-Dev': '1' };
const DOCS = 'https://nijasc.github.io/ktor-svelte';
const KEPT_REQUESTS = 500;
const RUNTIME_SAMPLES = 90;
const THEME_KEY = 'ktor-svelte-dev-theme';

function readTheme() {
    try {
        const saved = localStorage.getItem(THEME_KEY);
        return saved === 'light' || saved === 'dark' ? saved : 'system';
    } catch {
        return 'system';
    }
}

function applyTheme(theme) {
    if (theme === 'light' || theme === 'dark') document.documentElement.dataset.theme = theme;
    else delete document.documentElement.dataset.theme;
}

function saveTheme(theme) {
    try {
        if (theme === 'system') localStorage.removeItem(THEME_KEY);
        else localStorage.setItem(THEME_KEY, theme);
    } catch {
        return;
    }
}

function setUpTheme() {
    const select = document.getElementById('theme');
    const theme = readTheme();
    applyTheme(theme);
    if (!select) return;
    select.value = theme;
    select.addEventListener('change', () => {
        applyTheme(select.value);
        saveTheme(select.value);
    });
}

applyTheme(readTheme());

function h(tag, props, ...children) {
    const node = document.createElement(tag);
    for (const [name, value] of Object.entries(props ?? {})) {
        if (value === undefined || value === null || value === false) continue;
        if (name === 'class') node.className = value;
        else if (name === 'text') node.textContent = String(value);
        else if (name === 'value') node.value = value;
        else if (name === 'checked') node.checked = Boolean(value);
        else if (name === 'style') Object.assign(node.style, value);
        else if (name.startsWith('on') && typeof value === 'function') node.addEventListener(name.slice(2), value);
        else node.setAttribute(name, value === true ? '' : String(value));
    }
    append(node, children);
    return node;
}

function append(node, children) {
    for (const child of children.flat(Infinity)) {
        if (child === undefined || child === null || child === false) continue;
        node.append(child instanceof Node ? child : document.createTextNode(String(child)));
    }
    return node;
}

function svg(paths, className = 'nav-icon') {
    const ns = 'http://www.w3.org/2000/svg';
    const icon = document.createElementNS(ns, 'svg');
    icon.setAttribute('viewBox', '0 0 24 24');
    icon.setAttribute('fill', 'none');
    icon.setAttribute('stroke', 'currentColor');
    icon.setAttribute('stroke-width', '2');
    icon.setAttribute('stroke-linecap', 'round');
    icon.setAttribute('stroke-linejoin', 'round');
    icon.setAttribute('aria-hidden', 'true');
    icon.setAttribute('class', className);
    const path = document.createElementNS(ns, 'path');
    path.setAttribute('d', paths);
    icon.append(path);
    return icon;
}

const ICONS = {
    overview: 'M3 3h7v7H3zM14 3h7v7h-7zM14 14h7v7h-7zM3 14h7v7H3z',
    requests: 'M22 12h-4l-3 9L9 3l-3 9H2',
    performance: 'M12 14l4-4M3.34 19a10 10 0 1 1 17.32 0',
    runtime: 'M5 5h14v14H5zM9 9h6v6H9zM9 1v4M15 1v4M9 19v4M15 19v4M1 9h4M1 15h4M19 9h4M19 15h4',
    routes: 'M6 3v12M18 9a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM6 21a3 3 0 1 0 0-6 3 3 0 0 0 0 6zM18 9a9 9 0 0 1-9 9',
    config: 'M4 21v-7M4 10V3M12 21v-9M12 8V3M20 21v-5M20 12V3M1 14h6M9 8h6M17 16h6',
    environment: 'M4 17l6-6-6-6M12 19h8',
    database: 'M12 2c4.97 0 9 1.34 9 3s-4.03 3-9 3-9-1.34-9-3 4.03-3 9-3zM3 5v14c0 1.66 4.03 3 9 3s9-1.34 9-3V5M3 12c0 1.66 4.03 3 9 3s9-1.34 9-3',
    emails: 'M3 5h18v14H3zM3 7l9 6 9-6',
    frontend: 'M3 3h18v18H3zM3 9h18M9 21V9',
    cookies: 'M12 2a10 10 0 1 0 10 10 4 4 0 0 1-5-5 4 4 0 0 1-5-5zM8.5 8.5h.01M16 15.5h.01M12 12h.01M11 17h.01M7 14h.01',
    translations: 'M5 8l6 6M4 14l6-6 2-3M2 5h12M7 2h1M22 22l-5-10-5 10M14 18h6',
    tools: 'M14.7 6.3a1 1 0 0 0 0 1.4l1.6 1.6a1 1 0 0 0 1.4 0l3.77-3.77a6 6 0 0 1-7.94 7.94l-6.91 6.91a2.12 2.12 0 0 1-3-3l6.91-6.91a6 6 0 0 1 7.94-7.94l-3.76 3.76z'
};

async function getJson(path) {
    try {
        const response = await fetch(path, { headers: { accept: 'application/json' }, cache: 'no-store' });
        const type = response.headers.get('content-type') ?? '';
        if (!response.ok || !type.includes('json')) return { ok: false, status: response.status };
        return { ok: true, status: response.status, data: await response.json() };
    } catch {
        return { ok: false, status: 0 };
    }
}

async function post(path) {
    try {
        const response = await fetch(path, { method: 'POST', headers: DEV_HEADER });
        return response.ok;
    } catch {
        return false;
    }
}

function millis(ms) {
    if (ms === undefined || ms === null) return '';
    if (ms < 10) return `${ms.toFixed(1)} ms`;
    if (ms < 1000) return `${Math.round(ms)} ms`;
    return `${(ms / 1000).toFixed(ms < 10000 ? 2 : 1)} s`;
}

function bytes(value) {
    if (value === undefined || value === null) return '';
    if (value < 1024) return `${value} B`;
    if (value < 1024 * 1024) return `${(value / 1024).toFixed(1)} KB`;
    if (value < 1024 * 1024 * 1024) return `${(value / 1024 / 1024).toFixed(1)} MB`;
    return `${(value / 1024 / 1024 / 1024).toFixed(2)} GB`;
}

function percent(share) {
    if (share > 0 && share < 0.01) return 'under 1%';
    return `${Math.round(share * 100)}%`;
}

function uptime(ms) {
    const seconds = Math.floor(ms / 1000);
    if (seconds < 60) return `${seconds} s`;
    const minutes = Math.floor(seconds / 60);
    if (minutes < 60) return `${minutes} min ${seconds % 60} s`;
    const hours = Math.floor(minutes / 60);
    return `${hours} h ${minutes % 60} min`;
}

function clock(at) {
    return new Date(at).toLocaleTimeString([], { hour: '2-digit', minute: '2-digit', second: '2-digit', hourCycle: 'h23' });
}

function ago(at) {
    const seconds = Math.max(0, Math.round((Date.now() - at) / 1000));
    if (seconds < 5) return 'just now';
    if (seconds < 60) return `${seconds} s ago`;
    if (seconds < 3600) return `${Math.floor(seconds / 60)} min ago`;
    return clock(at);
}

function statusTone(status) {
    if (status >= 500) return 'bad';
    if (status >= 400) return 'warn';
    if (status >= 300) return 'info';
    return 'ok';
}

function pill(text, tone = '') {
    return h('span', { class: `pill ${tone}`.trim(), text });
}

function methodTag(method) {
    return h('span', { class: `method ${method}`, text: method });
}

function empty(title, text, code, action) {
    return h(
        'div',
        { class: 'empty' },
        h('strong', { text: title }),
        text ? h('p', { text }) : null,
        code ? h('pre', { class: 'code', text: code }) : null,
        code ? button('Copy snippet', () => copyText(code), { small: true }) : null,
        action ?? null
    );
}

function loading() {
    return h('div', { class: 'loading', text: 'Loading...' });
}

function card(title, options, ...body) {
    const { sub, tools, flush, id } = options ?? {};
    return h(
        'section',
        { class: 'card', id, 'aria-label': title },
        h('div', { class: 'card-head' }, h('div', { class: 'card-heading' }, h('h2', { text: title }), sub ? h('p', { class: 'card-description', text: sub }) : null), tools ? h('div', { class: 'card-tools' }, tools) : null),
        h('div', { class: flush ? 'card-body flush' : 'card-body' }, body)
    );
}

function table(columns, rows, rowClass) {
    const head = h('tr', {}, columns.map((column) => h('th', { class: column.num ? 'num' : null, scope: 'col', text: column.label })));
    const body = rows.map((row) =>
        h(
            'tr',
            { class: rowClass ? rowClass(row) : null },
            columns.map((column) => {
                const value = column.cell(row);
                return h('td', { class: column.num ? 'num' : column.nowrap ? 'nowrap' : null }, value);
            })
        )
    );
    return h('div', { class: 'table-wrap' }, h('table', {}, h('thead', {}, head), h('tbody', {}, body)));
}

function kv(pairs) {
    return h(
        'dl',
        { class: 'kv' },
        pairs.filter((pair) => pair && pair[1] !== undefined && pair[1] !== null && pair[1] !== '').map(([label, value]) => [h('dt', {}, label), h('dd', {}, value)])
    );
}

function tile(label, value, options) {
    const { tone, note, href } = options ?? {};
    return h(href ? 'a' : 'div', { class: `tile ${tone ?? ''}`.trim(), href }, h('div', { class: 'tile-label', text: label }), h('div', { class: 'tile-value', text: value }), note ? h('div', { class: 'tile-note', text: note }) : null);
}

function button(label, onclick, options) {
    const { tone, title, small, disabled } = options ?? {};
    return h('button', { type: 'button', class: ['btn', tone, small ? 'small' : ''].filter(Boolean).join(' '), title, disabled, onclick }, label);
}

function bar(share, tone = '') {
    return h('div', { class: 'bar-track' }, h('div', { class: `bar-fill ${tone}`.trim(), style: { width: `${Math.max(1, Math.min(100, share * 100))}%` } }));
}

let toastTimer;
function toast(text) {
    document.querySelector('.toast')?.remove();
    const note = h('div', { class: 'toast', role: 'status', text });
    document.body.append(note);
    clearTimeout(toastTimer);
    toastTimer = setTimeout(() => note.remove(), 2400);
}

async function copyText(text) {
    try {
        await navigator.clipboard.writeText(text);
    } catch {
        const area = h('textarea', { value: text });
        document.body.append(area);
        area.select();
        document.execCommand('copy');
        area.remove();
    }
    toast('Copied to the clipboard');
}

async function openInEditor(path, line) {
    try {
        const response = await fetch(`${BASE}/open?file=${encodeURIComponent(path)}&line=${line ?? 1}`);
        toast(response.ok ? 'Opening in your editor' : await response.text());
    } catch {
        toast('The app did not answer.');
    }
}

function sourceLink(source) {
    if (!source) return h('span', { class: 'faint', text: 'unknown' });
    const where = `${source.file}:${source.line}`;
    if (!source.path && !source.sourcePath) return h('code', { class: 'muted', text: where });
    return h('button', { type: 'button', class: 'link-button mono', title: `Open ${where} in your editor`, onclick: () => openInEditor(source.path ?? source.sourcePath, source.line) }, where);
}

const state = {
    config: null,
    status: null,
    app: null,
    frontend: null,
    translations: null,
    migrations: null,
    emails: null,
    runtime: null,
    requests: [],
    compileErrors: [],
    connected: false,
    restarted: false
};

let requestSeq = 0;

const sections = [];
const byId = new Map();
let current = null;
let timer = null;
let polling = false;

function defineSection(definition) {
    sections.push(definition);
    byId.set(definition.id, definition);
}

function settingsOf() {
    return state.config?.settings ?? {};
}

function emailsCaught() {
    if (!state.config) return true;
    return state.config.developmentMode && settingsOf().dev?.catchEmails !== false;
}

async function loadEmails() {
    if (!emailsCaught()) {
        state.emails = null;
        return { ok: false, status: 404 };
    }
    const result = await getJson(`${BASE}/emails`);
    state.emails = result.ok ? result.data : null;
    return result;
}

async function loadConfig() {
    const result = await getJson(`${BASE}/config`);
    if (result.ok) state.config = result.data;
    return state.config;
}

function pageHead(section, ...actions) {
    return h(
        'div',
        { class: 'page-head' },
        h('div', {}, h('h1', { text: section.title ?? section.label }), section.intro ? h('p', { text: section.intro }) : null),
        h('div', { class: 'page-actions' }, actions)
    );
}

function refreshButton(run) {
    return button('Refresh', run, { title: 'Load again (r)' });
}

function startStreams() {
    stopStreams();
    const requests = new EventSource(`${BASE}/requests`);
    requests.onopen = () => {
        state.requests = [];
        const wasDown = state.connected === false && state.restarted;
        state.connected = true;
        setLive();
        if (wasDown) {
            state.restarted = false;
            state.migrations = null;
            state.frontend = null;
            void loadConfig().then(() => current?.refresh?.());
        }
        scheduleRequests();
    };
    requests.onerror = () => {
        state.connected = false;
        state.restarted = true;
        setLive();
        if (requests.readyState === EventSource.CLOSED) setTimeout(() => !document.hidden && startStreams.sources?.includes(requests) && startStreams(), 2000);
    };
    requests.onmessage = (event) => {
        const entry = JSON.parse(event.data);
        if (state.clearedAt && entry.at <= state.clearedAt) return;
        entry.seq = ++requestSeq;
        state.requests.push(entry);
        if (state.requests.length > KEPT_REQUESTS) state.requests.shift();
        scheduleRequests();
    };
    const errors = new EventSource(`${BASE}/compile-errors`);
    errors.onmessage = (event) => {
        state.compileErrors = JSON.parse(event.data);
        updateBadges();
        if (current?.id === 'frontend' || current?.id === 'overview') current.refresh?.({ quiet: true });
    };
    startStreams.sources = [requests, errors];
}

function stopStreams() {
    for (const source of startStreams.sources ?? []) source.close();
    startStreams.sources = [];
}

let requestsFrame = 0;
function scheduleRequests() {
    if (requestsFrame) return;
    requestsFrame = requestAnimationFrame(() => {
        requestsFrame = 0;
        updateBadges();
        if (current?.onRequests) current.onRequests();
    });
}

function setLive() {
    const live = document.getElementById('live');
    const text = live.querySelector('.live-text');
    if (document.hidden) {
        live.className = 'live';
        text.textContent = 'Paused while hidden';
    } else if (state.connected) {
        live.className = 'live on';
        text.textContent = 'Live';
    } else if (state.restarted) {
        live.className = 'live off';
        text.textContent = 'Waiting for the app';
    } else {
        live.className = 'live';
        text.textContent = 'Connecting';
    }
}

function badge(id, value, tone = '') {
    const node = document.querySelector(`[data-badge="${id}"]`);
    if (!node) return;
    node.textContent = value ? String(value) : '';
    node.className = `nav-badge ${tone}`.trim();
}

function updateBadges() {
    const failed = state.requests.filter((entry) => entry.status >= 500).length;
    badge('requests', failed || state.requests.length, failed ? 'bad' : '');
    badge('frontend', state.compileErrors.length, 'bad');
    const migrations = state.migrations;
    badge('database', migrations?.failed ? '!' : migrations?.pending, migrations?.failed ? 'bad' : 'warn');
    badge('emails', state.emails?.length);
    const gaps = translationGaps(state.translations);
    badge('translations', gaps.missing || gaps.broken || gaps.untranslated, gaps.missing || gaps.broken ? 'bad' : 'warn');
    badge('overview', alerts().filter((alert) => alert.tone === 'bad').length, 'bad');
}

function alerts() {
    const list = [];
    if (state.compileErrors.length > 0) {
        const count = state.compileErrors.length;
        list.push({ tone: 'bad', text: `Kotlin does not compile: ${count} error${count === 1 ? '' : 's'}. The app keeps running the last version that compiled.`, href: '#frontend' });
    }
    const failed = state.requests.filter((entry) => entry.status >= 500);
    if (failed.length > 0) list.push({ tone: 'bad', text: `${failed.length} API call${failed.length === 1 ? '' : 's'} failed on the server. The last one: ${failed.at(-1).method} ${failed.at(-1).path}.`, href: '#requests' });
    const status = state.status;
    if (status?.health === 'down') list.push({ tone: 'bad', text: 'A health check fails, so /_ktor-svelte/health answers 503.', href: '#overview' });
    const dev = status?.status?.dev;
    if (dev?.proxy && dev.reachable === false) list.push({ tone: 'warn', text: `Vite does not answer at ${dev.url}. Pages come from the last build until it does.`, href: '#overview' });
    const migrations = state.migrations;
    if (migrations?.failed) list.push({ tone: 'bad', text: 'The last Flyway migration failed.', href: '#database' });
    else if (migrations?.pending > 0) list.push({ tone: 'warn', text: `${migrations.pending} Flyway migration${migrations.pending === 1 ? ' is' : 's are'} pending.`, href: '#database' });
    for (const shadow of state.app?.shadowedPages ?? []) list.push({ tone: 'warn', text: `The Ktor route GET ${shadow.route} hides the page ${shadow.page}.`, href: '#routes' });
    const problems = (state.app?.warmUp?.results ?? []).filter((result) => result.problem);
    if (problems.length > 0) list.push({ tone: 'warn', text: `Warm-up: ${problems.map((result) => `GET ${result.path} ${result.problem}`).join(', ')}.`, href: '#overview' });
    const gaps = translationGaps(state.translations);
    if (gaps.missing) list.push({ tone: 'bad', text: `${gaps.missing} translation${gaps.missing === 1 ? ' is' : 's are'} missing, so the build fails.`, href: '#translations' });
    else if (gaps.broken) list.push({ tone: 'bad', text: `${gaps.broken} translation${gaps.broken === 1 ? ' has' : 's have'} broken parameters or plurals.`, href: '#translations' });
    for (const run of state.frontend?.typescript?.runs ?? []) {
        if (!run.succeeded) list.push({ tone: 'bad', text: `TypeScript was not generated: ${run.problem ?? 'see the server log'}`, href: '#frontend' });
    }
    return list;
}

function translationGaps(data) {
    const gaps = { missing: 0, broken: 0, untranslated: 0 };
    if (!data?.ready) return gaps;
    for (const message of data.messages) {
        const base = message.values[data.default];
        for (const locale of data.locales) {
            const value = message.values[locale];
            if (value === null || value === undefined || value.trim() === '') gaps.missing++;
            else if (message.problems[locale]) gaps.broken++;
            else if (locale !== data.default && value === base) gaps.untranslated++;
        }
    }
    return gaps;
}

function renderNav() {
    const nav = document.getElementById('nav');
    let group = '';
    for (const section of sections) {
        if (section.group !== group) {
            group = section.group;
            nav.append(h('div', { class: 'nav-group', text: group }));
        }
        nav.append(
            h(
                'a',
                { href: `#${section.id}`, 'data-section': section.id },
                svg(ICONS[section.id]),
                h('span', { class: 'nav-label', text: section.label }),
                h('span', { class: 'nav-badge', 'data-badge': section.id })
            )
        );
    }
}

function renderTop() {
    const info = document.getElementById('top-info');
    const status = state.status;
    info.replaceChildren();
    if (!status) return;
    const app = status.app ?? {};
    if (app.version) info.append(pill(`app ${app.version}${app.commit ? ` (${app.commit})` : ''}`, 'accent'));
    for (const [name, version] of Object.entries(status.versions ?? {})) info.append(h('span', { text: `${name} ${version}` }));
}

function show(id) {
    const section = byId.get(id) ?? sections[0];
    if (current === section) return;
    stopTimer();
    current?.leave?.();
    current = section;
    for (const link of document.querySelectorAll('.nav a')) {
        if (link.dataset.section === section.id) link.setAttribute('aria-current', 'page');
        else link.removeAttribute('aria-current');
    }
    document.title = `${section.label} - ktor-svelte dev`;
    const main = document.getElementById('main');
    main.replaceChildren();
    section.mount(main);
    void section.refresh?.();
    startTimer();
}

function startTimer() {
    stopTimer();
    if (!current?.every || document.hidden) return;
    timer = setInterval(() => {
        if (polling) return;
        polling = true;
        Promise.resolve(current.refresh?.({ quiet: true })).finally(() => {
            polling = false;
        });
    }, current.every);
}

function stopTimer() {
    if (timer) clearInterval(timer);
    timer = null;
}

function body(container) {
    const node = h('div', { class: 'sections' }, loading());
    container.append(node);
    return node;
}

defineSection({
    id: 'overview',
    label: 'Overview',
    group: 'Monitor',
    intro: 'Status of the running app and anything that needs attention.',
    every: 5000,
    mount(container) {
        this.body = body(container);
        container.prepend(pageHead(this, refreshButton(() => this.refresh())));
    },
    onRequests() {
        this.draw();
    },
    async refresh() {
        const [status, app, runtime] = await Promise.all([getJson(`${BASE}/status`), getJson(`${BASE}/app`), getJson(`${BASE}/runtime`), loadEmails()]);
        if (status.ok) state.status = status.data;
        if (app.ok) state.app = app.data;
        if (runtime.ok) state.runtime = runtime.data;
        if (!state.migrations) {
            const migrations = await getJson(`${BASE}/migrations`);
            if (migrations.ok) state.migrations = migrations.data;
        }
        if (!state.frontend) {
            const frontend = await getJson(`${BASE}/frontend`);
            if (frontend.ok) state.frontend = frontend.data;
        }
        renderTop();
        updateBadges();
        this.draw();
    },
    draw() {
        if (!this.body || !state.status) return;
        const status = state.status;
        const dev = status.status?.dev ?? {};
        const build = status.status?.build ?? {};
        const calls = state.requests;
        const failed = calls.filter((entry) => entry.status >= 500).length;
        const clientErrors = calls.filter((entry) => entry.status >= 400 && entry.status < 500).length;
        const heap = state.runtime?.heap;
        const heapShare = heap?.max ? heap.used / heap.max : null;
        const list = alerts();
        const alertList = h(
            'div',
            { class: 'alerts', role: 'list' },
            list.length === 0
                ? h('div', { class: 'alert ok', role: 'listitem' }, pill('OK', 'ok'), h('span', { class: 'alert-text', text: 'No problems found.' }))
                : list.map((alert) => h('div', { class: `alert ${alert.tone}`, role: 'listitem' }, pill(alert.tone === 'bad' ? 'Error' : 'Warning', alert.tone), h('span', { class: 'alert-text', text: alert.text }), h('a', { href: alert.href, text: 'Show' })))
        );
        const healthTone = status.health === 'up' ? 'ok' : status.health === 'down' ? 'bad' : '';
        const tiles = h(
            'div',
            { class: 'tiles' },
            tile('Health', status.health === 'no health checks' ? 'No checks' : status.health === 'up' ? 'Up' : 'Down', { tone: healthTone, note: status.health === 'no health checks' ? 'healthCheck { } adds one' : 'from your health checks' }),
            tile('Vite', dev.proxy ? (dev.reachable ? 'Reachable' : 'Not answering') : 'Off', { tone: dev.proxy ? (dev.reachable ? 'ok' : 'warn') : '', note: dev.url }),
            tile('API calls', String(calls.length), { tone: failed ? 'bad' : clientErrors ? 'warn' : '', note: failed || clientErrors ? `${failed} failed, ${clientErrors} refused` : 'since this page opened', href: '#requests' }),
            tile('Heap', heap ? bytes(heap.used) : '-', { tone: heapShare > 0.85 ? 'bad' : heapShare > 0.7 ? 'warn' : '', note: heap?.max ? `${percent(heapShare)} of ${bytes(heap.max)}` : 'no limit set', href: '#runtime' }),
            tile('Uptime', state.runtime ? uptime(state.runtime.uptime) : '-', { note: state.runtime ? `${state.runtime.threads.live} threads` : '' }),
            tile('Emails caught', state.emails ? String(state.emails.length) : 'Off', { note: state.emails ? 'not sent, kept here' : 'see Emails', href: '#emails' })
        );
        const app = status.app ?? {};
        const appCard = card(
            'App',
            {},
            kv([
                ['Version', app.version ?? h('span', { class: 'faint', text: 'not set' })],
                ['Commit', app.commit ? h('code', { text: app.commit }) : null],
                ['Built', app.built],
                ...Object.entries(status.versions ?? {}).map(([name, version]) => [name, version])
            ])
        );
        const buildCard = card(
            'Frontend build and dev proxy',
            {},
            kv([
                ['Dev proxy', dev.proxy ? h('span', {}, h('code', { text: dev.url }), ' ', pill(dev.reachable ? 'reachable' : 'not answering', dev.reachable ? 'ok' : 'warn')) : 'off'],
                ['Build', build.present ? pill('present', 'ok') : h('span', {}, pill('none', 'warn'), h('span', { class: 'muted', text: ' pages come from Vite only' }))],
                ['Files', build.present ? String(build.files) : null],
                ['Fingerprint', build.fingerprint ? h('code', { title: build.fingerprint, text: build.fingerprint.slice(0, 16) }) : null],
                ['Manifest format', build.formatVersion ? String(build.formatVersion) : null]
            ])
        );
        this.body.replaceChildren(alertList, tiles, h('div', { class: 'grid two' }, appCard, buildCard, startupCard(), warmUpCard(), settingsCard()));
    },
    leave() {
        this.body = null;
    }
});

function startupCard() {
    const startup = state.app?.startup;
    if (!startup?.enabled) return card('Startup timing', {}, empty('Startup timing is off.', 'Turn it on to see what the startup time was spent on.', 'install(Svelte) {\n    dev { startupTiming = true }\n}'));
    if (startup.totalMs === undefined) return card('Startup timing', {}, empty('The app is still starting.', 'The timing shows once the port is open.'));
    const longest = Math.max(1, ...startup.phases.map((phase) => phase.ms), ...(startup.steps ?? []).map((step) => step.ms));
    const rows = (items) => items.map((item) => h('div', { class: 'bar-row' }, h('span', { text: item.name }), bar(item.ms / longest), h('span', { class: 'num mono', text: millis(item.ms) })));
    return card(
        'Startup timing',
        { sub: `${millis(startup.totalMs)} in total` },
        h('div', { class: 'bars' }, rows(startup.phases)),
        startup.steps?.length
            ? [h('div', { class: 'section-label', text: 'Your steps' }), h('div', { class: 'bars' }, rows(startup.steps))]
            : h('p', { class: 'note' }, 'Wrap slow parts of your own startup in ', h('code', { text: 'startupStep("name") { }' }), ' to see them here.')
    );
}

function warmUpCard() {
    const warmUp = state.app?.warmUp;
    if (!warmUp || warmUp.paths.length === 0) return card('Warm-up', {}, empty('No warm-up calls.', 'The app can call some of its own routes before it reports ready, so the first real request is not slow.', 'install(Svelte) {\n    warmUp("/", "/api/me")\n}'));
    return card(
        'Warm-up',
        { sub: warmUp.done ? `done${warmUp.ms !== undefined ? ` in ${millis(warmUp.ms)}` : ''}` : 'running' },
        warmUp.results.length
            ? table(
                  [
                      { label: 'Path', cell: (row) => h('code', { text: row.path }) },
                      { label: 'Status', cell: (row) => (row.status ? pill(String(row.status), statusTone(row.status)) : pill('failed', 'bad')) },
                      { label: 'Problem', cell: (row) => row.problem ?? '' }
                  ],
                  warmUp.results
              )
            : h('div', { class: 'chips' }, warmUp.paths.map((path) => h('span', { class: 'chip', text: path })))
    );
}

function settingsCard() {
    const settings = state.status?.settings ?? [];
    return card(
        'Settings in effect',
        { tools: h('a', { href: '#config', text: 'All settings' }) },
        h(
            'dl',
            { class: 'kv' },
            settings.map((line) => {
                const at = line.indexOf(': ');
                return at < 0 ? [h('dt', { text: line }), h('dd', {})] : [h('dt', { text: line.slice(0, at) }), h('dd', { text: line.slice(at + 2) })];
            })
        )
    );
}

defineSection({
    id: 'requests',
    label: 'Requests',
    group: 'Monitor',
    intro: 'API calls the app answers, live. Select a call to see its SQL, payload, validation errors and exception.',
    filter: { text: '', method: '', status: '' },
    paused: false,
    selected: null,
    mount(container) {
        const search = h('input', {
            class: 'input grow',
            type: 'search',
            placeholder: 'Filter by path, status or request ID',
            'aria-label': 'Filter requests',
            'data-filter': '',
            value: this.filter.text,
            oninput: (event) => {
                this.filter.text = event.target.value;
                this.draw();
            }
        });
        const methods = h(
            'select',
            {
                class: 'input',
                'aria-label': 'Method',
                onchange: (event) => {
                    this.filter.method = event.target.value;
                    this.draw();
                }
            },
            ['', 'GET', 'POST', 'PUT', 'PATCH', 'DELETE'].map((method) => h('option', { value: method, text: method || 'All methods' }))
        );
        methods.value = this.filter.method;
        const statuses = h('div', { class: 'segmented', role: 'group', 'aria-label': 'Status' });
        for (const [value, label] of [['', 'All'], ['2', '2xx'], ['3', '3xx'], ['4', '4xx'], ['5', '5xx']]) {
            statuses.append(
                h('button', {
                    type: 'button',
                    'aria-pressed': String(this.filter.status === value),
                    text: label,
                    onclick: (event) => {
                        this.filter.status = value;
                        for (const other of statuses.children) other.setAttribute('aria-pressed', String(other === event.currentTarget));
                        this.draw();
                    }
                })
            );
        }
        this.pause = button(this.paused ? 'Resume' : 'Pause', () => {
            this.paused = !this.paused;
            this.pause.textContent = this.paused ? 'Resume' : 'Pause';
            this.draw();
        });
        this.count = h('span', { class: 'note' });
        container.append(
            pageHead(
                this,
                this.pause,
                button('Clear', () => {
                    state.clearedAt = state.requests.at(-1)?.at ?? Date.now();
                    state.requests = [];
                    this.selected = null;
                    this.draw();
                    updateBadges();
                })
            ),
            h('div', { class: 'toolbar' }, search, methods, statuses, this.count)
        );
        this.list = h('div', { class: 'list', role: 'listbox', 'aria-label': 'API calls' });
        this.detail = h('div', { class: 'detail' });
        container.append(h('div', { class: 'split' }, h('section', { class: 'card', 'aria-label': 'API calls' }, this.list), this.detail));
        this.list.addEventListener('keydown', (event) => {
            if (event.key !== 'ArrowDown' && event.key !== 'ArrowUp') return;
            event.preventDefault();
            const rows = [...this.list.querySelectorAll('.req')];
            const at = rows.indexOf(document.activeElement);
            const next = rows[Math.max(0, Math.min(rows.length - 1, at + (event.key === 'ArrowDown' ? 1 : -1)))];
            next?.focus();
            next?.click();
        });
        this.draw();
    },
    onRequests() {
        if (!this.paused) this.draw();
    },
    matches(entry) {
        const { text, method, status } = this.filter;
        if (method && entry.method !== method) return false;
        if (status && String(entry.status)[0] !== status) return false;
        if (!text) return true;
        const needle = text.toLowerCase();
        return [entry.path, String(entry.status), entry.id ?? '', entry.method, entry.error?.type ?? ''].some((value) => value.toLowerCase().includes(needle));
    },
    draw() {
        if (!this.list) return;
        const shown = state.requests.filter((entry) => this.matches(entry)).reverse();
        this.count.textContent = `${shown.length} of ${state.requests.length} calls${this.paused ? ', paused' : ''}`;
        this.list.replaceChildren();
        if (state.requests.length === 0) {
            this.list.append(empty('No API calls yet.', 'Calls to your API prefixes appear here as the app answers them. The server keeps the last 100.', null, h('a', { class: 'btn small', href: '/', target: '_blank', rel: 'noopener', text: 'Open app' })));
        } else if (shown.length === 0) {
            this.list.append(empty('No call matches the filter.'));
        }
        for (const entry of shown) {
            const flags = [];
            if (entry.error) flags.push(pill(entry.error.type.split('.').at(-1), 'bad'));
            if (entry.fields) flags.push(pill(`${Object.keys(entry.fields).length} invalid field${Object.keys(entry.fields).length === 1 ? '' : 's'}`, 'warn'));
            if (entry.sql) flags.push(pill(`${entry.sql.count} SQL${entry.sql.repeated ? `, ${entry.sql.repeated}x the same` : ''}`, entry.sql.repeated ? 'warn' : ''));
            if (entry.size?.bytes >= 100 * 1024) flags.push(pill('large answer', 'warn'));
            const row = h(
                'button',
                {
                    type: 'button',
                    class: 'req',
                    role: 'option',
                    'aria-selected': String(this.selected?.seq === entry.seq),
                    onclick: () => {
                        this.selected = entry;
                        for (const other of this.list.querySelectorAll('.req')) other.setAttribute('aria-selected', String(other === row));
                        this.drawDetail();
                    }
                },
                h('span', { class: 'time', text: clock(entry.at) }),
                methodTag(entry.method),
                h('span', { class: 'path', title: entry.path, text: entry.path }),
                pill(String(entry.status), statusTone(entry.status)),
                h('span', { class: 'num', text: millis(entry.ms) }),
                h('span', { class: 'num size', text: entry.size ? bytes(entry.size.bytes) : '' }),
                flags.length ? h('span', { class: 'flags' }, flags) : null
            );
            this.list.append(row);
        }
        this.drawDetail();
    },
    drawDetail() {
        const entry = this.selected;
        if (!entry) {
            this.detail.replaceChildren(card('Details', {}, empty('No call selected.', 'Select a call to see its timing, size, SQL, validation errors and exception. Arrow keys move through the list.')));
            return;
        }
        const replayable = (entry.method === 'GET' || entry.method === 'HEAD') && !entry.path.includes('***');
        const why = entry.path.includes('***') ? 'A value in the query was hidden as sensitive, so the call cannot be repeated from here.' : 'This page did not see the body of this call. Replay it from the dev panel of the page that made it.';
        const tools = [
            button('Replay', () => replay(entry), { small: true, disabled: !replayable, title: replayable ? 'Send this call again' : why }),
            button('Copy as curl', () => copyText(curl(entry)), { small: true, title: replayable ? 'Copy this call as a curl command' : 'Copies the call without its body' }),
            entry.id ? button('Copy request ID', () => copyText(entry.id), { small: true }) : null
        ];
        const parts = [
            h('div', { class: 'detail-title' }, methodTag(entry.method), h('span', { text: entry.path }), pill(String(entry.status), statusTone(entry.status))),
            h('div', { class: 'section-label', text: 'Call' }),
            kv([
                ['At', `${new Date(entry.at).toLocaleString()}`],
                ['Server time', millis(entry.ms)],
                ['Request ID', entry.id ? h('code', { text: entry.id }) : null],
                ['Handler', sourceLink(entry.source)],
                ['Answer', entry.size ? bytes(entry.size.bytes) : null]
            ])
        ];
        if (entry.size?.fields?.length) {
            parts.push(h('div', { class: 'section-label', text: 'Largest fields in the answer' }));
            const largest = Math.max(...entry.size.fields.map((field) => field.bytes));
            parts.push(
                h(
                    'div',
                    { class: 'bars' },
                    entry.size.fields.map((field) => h('div', { class: 'bar-row' }, h('code', { text: field.name + (field.items === undefined ? '' : ` (${field.items} items)`) }), bar(field.bytes / largest), h('span', { class: 'num mono', text: bytes(field.bytes) })))
                )
            );
        }
        if (entry.sql) {
            parts.push(h('div', { class: 'section-label', text: 'SQL' }));
            parts.push(kv([['Statements', String(entry.sql.count)], ['Time in SQL', millis(entry.sql.ms)], ['Repeated', entry.sql.repeated ? h('span', { class: 'warn-text', text: `the same statement ${entry.sql.repeated} times, which often means an N+1 query` }) : null]]));
            if (entry.sql.statement) parts.push(h('pre', { class: 'code', text: entry.sql.statement }));
        }
        if (entry.fields) {
            parts.push(h('div', { class: 'section-label', text: 'Validation errors' }));
            parts.push(table([{ label: 'Field', cell: (row) => h('code', { text: row[0] }) }, { label: 'Message', cell: (row) => row[1].join(' ') }], Object.entries(entry.fields)));
        }
        if (entry.error) {
            parts.push(h('div', { class: 'section-label', text: 'Exception' }));
            parts.push(h('p', { class: 'bad-text', style: { margin: '0 0 8px' } }, h('strong', { text: entry.error.type }), entry.error.message ? `: ${entry.error.message}` : ''));
            parts.push(
                h(
                    'pre',
                    { class: 'code' },
                    (entry.error.lines ?? []).map((line) =>
                        line.path
                            ? h('button', { type: 'button', class: 'link-button stack-line frame-own mono', title: 'Open in your editor', onclick: () => openInEditor(line.path, line.line) }, line.text)
                            : h('span', { class: 'stack-line', text: line.text })
                    )
                )
            );
        }
        this.detail.replaceChildren(card('Details', { tools }, parts));
    },
    leave() {
        this.list = null;
    }
});

function replay(entry) {
    fetch(entry.path, { method: entry.method, headers: { accept: 'application/json' }, credentials: 'same-origin' })
        .then((response) => toast(`Answered ${response.status}`))
        .catch(() => toast('The call failed.'));
}

function quoted(text) {
    return `'${text.replaceAll("'", `'\\''`)}'`;
}

function curl(entry) {
    const parts = ['curl', '-X', entry.method, quoted(location.origin + entry.path), '-H', quoted('Accept: application/json')];
    if (entry.id) parts.push('-H', quoted(`X-Request-Id: ${entry.id}`));
    return parts.join(' ');
}

defineSection({
    id: 'performance',
    label: 'Performance',
    group: 'Monitor',
    intro: 'Where the time goes: the slowest routes, percentiles per route, slow calls and what real page loads measured.',
    every: 5000,
    mount(container) {
        container.append(pageHead(this, refreshButton(() => this.refresh())));
        this.body = body(container);
    },
    async refresh() {
        const [slowest, status, app] = await Promise.all([getJson(`${BASE}/slowest`), getJson(`${BASE}/status`), getJson(`${BASE}/app`)]);
        if (status.ok) state.status = status.data;
        if (app.ok) state.app = app.data;
        if (!this.body) return;
        const refusals = state.status?.status?.refusals ?? {};
        const slow = state.app?.slowCalls ?? { calls: [] };
        const tiles = h(
            'div',
            { class: 'tiles' },
            tile('Cross-origin refused', String(refusals.crossOrigin ?? 0), { tone: refusals.crossOrigin ? 'warn' : '', note: 'by the origin check' }),
            tile('Bodies too large', String(refusals.bodyTooLarge ?? 0), { tone: refusals.bodyTooLarge ? 'warn' : '', note: 'over maxApiBodySize' }),
            tile('Rate limited', String(refusals.rateLimit ?? 0), { tone: refusals.rateLimit ? 'warn' : '', note: 'answered 429' }),
            tile('Slow calls', String(slow.calls.length), { tone: slow.calls.length ? 'warn' : '', note: slow.threshold ? `slower than ${slow.threshold}` : 'logging is off' })
        );
        this.body.replaceChildren(tiles, slowestCard(slowest.ok ? slowest.data : null), slowCallsCard(slow), metricsCard(), vitalsCard());
    },
    leave() {
        this.body = null;
    }
});

function slowestCard(data) {
    const rows = data?.slowest ?? [];
    if (rows.length === 0) return card('Slowest routes', {}, empty('No API calls yet.', 'Routes are ranked by the total time they took since the app started.'));
    const most = Math.max(...rows.map((row) => row.totalMs));
    return card(
        'Slowest routes',
        { sub: `by total time, ${data.routes} route${data.routes === 1 ? '' : 's'} called`, flush: true },
        table(
            [
                { label: 'Route', cell: (row) => h('span', {}, methodTag(row.method), h('code', { text: row.path })) },
                { label: 'Share', cell: (row) => bar(row.totalMs / most, row.failed ? 'bad' : '') },
                { label: 'Calls', num: true, cell: (row) => String(row.calls) },
                { label: 'Average', num: true, cell: (row) => millis(row.averageMs) },
                { label: 'Slowest', num: true, cell: (row) => millis(row.slowestMs) },
                { label: 'Total', num: true, cell: (row) => millis(row.totalMs) },
                { label: 'Failed', num: true, cell: (row) => (row.failed ? h('span', { class: 'bad-text', text: String(row.failed) }) : '') }
            ],
            rows
        )
    );
}

function slowCallsCard(slow) {
    if (!slow.threshold) return card('Slow calls', {}, empty('Slow call logging is off.', 'Set a threshold to log and list API calls that take longer.', 'install(Svelte) {\n    dev { slowApiCall = 500.milliseconds }\n}'));
    if (slow.calls.length === 0) return card('Slow calls', { sub: `slower than ${slow.threshold}` }, empty('No slow calls.', `Every API call answered within ${slow.threshold}.`));
    return card(
        'Slow calls',
        { sub: `slower than ${slow.threshold}, newest first`, flush: true },
        table(
            [
                { label: 'At', nowrap: true, cell: (row) => clock(row.at) },
                { label: 'Call', cell: (row) => h('span', {}, methodTag(row.method), h('code', { text: row.path })) },
                { label: 'Status', cell: (row) => (row.status ? pill(String(row.status), statusTone(row.status)) : '') },
                { label: 'Took', num: true, cell: (row) => h('span', { class: 'warn-text', text: millis(row.ms) }) },
                { label: 'Handler', cell: (row) => sourceLink(row.source) }
            ],
            slow.calls
        )
    );
}

function metricsCard() {
    const routes = state.status?.status?.routes ?? [];
    if (routes.length === 0) return card('Route metrics', {}, empty('No metrics yet.', 'Each route gets its count, average and 95th percentile once it has been called.'));
    return card(
        'Route metrics',
        { sub: 'pages and API routes since the app started', flush: true },
        table(
            [
                { label: 'Kind', cell: (row) => pill(row.kind, row.kind === 'api' ? 'info' : '') },
                { label: 'Route', cell: (row) => h('span', {}, methodTag(row.method), h('code', { text: row.route })) },
                { label: 'Count', num: true, cell: (row) => String(row.count) },
                { label: 'Average', num: true, cell: (row) => millis(row.averageMillis) },
                { label: 'p95', num: true, cell: (row) => h('strong', { text: millis(row.p95Millis) }) },
                { label: '4xx', num: true, cell: (row) => (row.clientErrors ? h('span', { class: 'warn-text', text: String(row.clientErrors) }) : '') },
                { label: '5xx', num: true, cell: (row) => (row.serverErrors ? h('span', { class: 'bad-text', text: String(row.serverErrors) }) : '') }
            ],
            [...routes].sort((a, b) => b.p95Millis - a.p95Millis)
        )
    );
}

function vitalValue(vital) {
    if (vital.name === 'CLS') return vital.average.toFixed(3);
    return millis(vital.average);
}

function vitalsCard() {
    const vitals = state.status?.status?.webVitals ?? [];
    if (vitals.length === 0) return card('Web vitals', {}, empty('No page timings yet.', 'With webVitals() on, browsers report load and interaction timings for each page.', 'install(Svelte) {\n    webVitals()\n}'));
    return card(
        'Web vitals',
        { sub: 'reported by browsers', flush: true },
        table(
            [
                { label: 'Page', cell: (row) => h('code', { text: row.page }) },
                { label: 'Metric', cell: (row) => h('strong', { text: row.name }) },
                { label: 'Average', num: true, cell: (row) => vitalValue(row) },
                { label: 'Samples', num: true, cell: (row) => String(row.count) },
                {
                    label: 'Good / needs work / poor',
                    cell: (row) => {
                        const total = Math.max(1, row.good + row.needsImprovement + row.poor);
                        return h(
                            'div',
                            { class: 'stack', title: `${row.good} good, ${row.needsImprovement} need improvement, ${row.poor} poor` },
                            h('span', { style: { width: `${(row.good / total) * 100}%`, background: 'var(--ok)' } }),
                            h('span', { style: { width: `${(row.needsImprovement / total) * 100}%`, background: 'var(--warn)' } }),
                            h('span', { style: { width: `${(row.poor / total) * 100}%`, background: 'var(--bad)' } })
                        );
                    }
                }
            ],
            vitals
        )
    );
}

defineSection({
    id: 'runtime',
    label: 'Runtime',
    group: 'Monitor',
    title: 'Memory and threads',
    intro: 'Heap, garbage collection and threads of the running JVM. Updates every 2 seconds.',
    every: 2000,
    samples: [],
    mount(container) {
        container.append(
            pageHead(
                this,
                button('Collect garbage', async () => {
                    await post(`${BASE}/runtime/gc`);
                    toast('Asked the JVM for a garbage collection');
                    void this.refresh();
                }, { title: 'See what memory is really still in use' })
            )
        );
        this.body = body(container);
    },
    async refresh() {
        const result = await getJson(`${BASE}/runtime`);
        if (!this.body) return;
        if (!result.ok) {
            this.body.replaceChildren(empty('The runtime view is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const runtime = (state.runtime = result.data);
        this.samples.push(runtime.heap.used);
        if (this.samples.length > RUNTIME_SAMPLES) this.samples.shift();
        const heap = runtime.heap;
        const limit = heap.max ?? heap.committed;
        const share = heap.used / limit;
        const tone = share > 0.85 ? 'bad' : share > 0.7 ? 'warn' : '';
        const tiles = h(
            'div',
            { class: 'tiles' },
            tile('Heap used', bytes(heap.used), { tone, note: `${percent(share)} of ${heap.max ? 'the limit' : 'committed'}` }),
            tile('Heap limit', heap.max ? bytes(heap.max) : 'none', { note: `${bytes(heap.committed)} committed` }),
            tile('Non-heap', bytes(runtime.nonHeap.used), { note: 'classes, code cache' }),
            tile('Threads', String(runtime.threads.live), { note: `${runtime.threads.daemon} daemon, peak ${runtime.threads.peak}` }),
            tile('Uptime', uptime(runtime.uptime), { note: `${runtime.processors} processors` })
        );
        const meter = h('div', { class: `meter ${tone}`.trim(), role: 'meter', 'aria-valuemin': '0', 'aria-valuemax': '100', 'aria-valuenow': String(Math.round(share * 100)), 'aria-label': 'Heap in use' }, h('span', { style: { width: `${share * 100}%` } }));
        const heapCard = card('Heap over time', { sub: `last ${this.samples.length} samples` }, meter, h('div', { style: { height: '10px' } }), sparkline(this.samples, limit));
        const states = Object.entries(runtime.threads.states);
        const threadCard = card(
            'Threads',
            {},
            kv([
                ['Live', String(runtime.threads.live)],
                ['Daemon', String(runtime.threads.daemon)],
                ['Peak', String(runtime.threads.peak)],
                ['Started in total', String(runtime.threads.started)]
            ]),
            h('div', { class: 'section-label', text: 'By state' }),
            h('div', { class: 'chips' }, states.map(([name, count]) => h('span', { class: 'chip', text: `${name} ${count}` })))
        );
        const gcCard = card(
            'Garbage collectors',
            { flush: true },
            table(
                [
                    { label: 'Collector', cell: (row) => row.name },
                    { label: 'Runs', num: true, cell: (row) => String(row.count) },
                    { label: 'Time', num: true, cell: (row) => millis(row.ms) }
                ],
                runtime.collectors
            )
        );
        this.body.replaceChildren(tiles, h('div', { class: 'grid two' }, heapCard, threadCard, gcCard));
    },
    leave() {
        this.body = null;
    }
});

function sparkline(samples, limit) {
    const ns = 'http://www.w3.org/2000/svg';
    const chart = document.createElementNS(ns, 'svg');
    chart.setAttribute('class', 'spark');
    chart.setAttribute('viewBox', `0 0 ${RUNTIME_SAMPLES - 1} 100`);
    chart.setAttribute('preserveAspectRatio', 'none');
    chart.setAttribute('role', 'img');
    chart.setAttribute('aria-label', 'Heap used over time');
    const top = Math.max(limit, ...samples);
    const offset = RUNTIME_SAMPLES - samples.length;
    const points = samples.map((value, index) => `${offset + index},${100 - (value / top) * 100}`);
    if (points.length > 0) {
        const area = document.createElementNS(ns, 'polygon');
        area.setAttribute('points', `${offset},100 ${points.join(' ')} ${RUNTIME_SAMPLES - 1},100`);
        const line = document.createElementNS(ns, 'polyline');
        line.setAttribute('points', points.join(' '));
        chart.append(area, line);
    }
    return chart;
}

function guardFor(path, guards, prefixes) {
    const matches = guards.filter((guard) => {
        const targets = prefixes.length ? [guard.page, ...prefixes.map((prefix) => prefix.replace(/\/$/, '') + guard.page)] : [guard.page];
        return targets.some((target) => path === target || path.startsWith(`${target}/`));
    });
    return matches.sort((a, b) => b.page.length - a.page.length)[0];
}

function guardPill(guard) {
    if (!guard) return h('span', { class: 'faint', text: 'public' });
    return guard.permission ? pill(guard.permission, 'accent') : pill('signed in', 'info');
}

defineSection({
    id: 'routes',
    label: 'Routes',
    group: 'App',
    title: 'Routes and pages',
    intro: 'Ktor routes and SvelteKit pages, who may open them, and their source files. Select a file to open it in your editor.',
    filter: '',
    kind: '',
    own: false,
    mount(container) {
        this.links = h('div', { class: 'page-actions' });
        const own = h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: this.own, onchange: (event) => ((this.own = event.target.checked), this.draw()) }), "ktor-svelte's own routes");
        const search = h('input', {
            class: 'input grow',
            type: 'search',
            placeholder: 'Filter by path, method or file',
            'aria-label': 'Filter routes',
            'data-filter': '',
            value: this.filter,
            oninput: (event) => {
                this.filter = event.target.value.toLowerCase();
                this.draw();
            }
        });
        const kinds = h('div', { class: 'segmented', role: 'group', 'aria-label': 'Kind' });
        for (const [value, label] of [['', 'All'], ['api', 'API'], ['other', 'Other routes'], ['pages', 'Pages']]) {
            kinds.append(
                h('button', {
                    type: 'button',
                    'aria-pressed': String(this.kind === value),
                    text: label,
                    onclick: (event) => {
                        this.kind = value;
                        for (const other of kinds.children) other.setAttribute('aria-pressed', String(other === event.currentTarget));
                        this.draw();
                    }
                })
            );
        }
        container.append(pageHead(this, this.links, refreshButton(() => this.refresh())), h('div', { class: 'toolbar' }, search, kinds, own));
        this.body = body(container);
    },
    async refresh() {
        const [routes, app] = await Promise.all([getJson(`${BASE}/routes`), getJson(`${BASE}/app`), state.config ? null : loadConfig()]);
        if (app.ok) state.app = app.data;
        this.data = routes.ok ? routes.data : null;
        this.draw();
    },
    draw() {
        if (!this.body) return;
        if (!this.data) {
            this.body.replaceChildren(empty('The route map is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const guards = state.app?.guards ?? [];
        const prefixes = settingsOf().apiPrefixes ?? [];
        this.links.replaceChildren(
            this.data.docs ? h('a', { class: 'btn', href: this.data.docs, target: '_blank', rel: 'noopener', text: 'API docs' }) : null,
            h('a', { class: 'btn', href: '/_ktor-svelte/routes', target: '_blank', rel: 'noopener', text: 'Route table' })
        );
        const needle = this.filter;
        const hit = (...values) => !needle || values.some((value) => (value ?? '').toLowerCase().includes(needle));
        const listed = this.data.routes.filter((route) => this.own || !route.path.startsWith('/_ktor-svelte/'));
        const routes = listed.filter((route) => hit(route.path, route.method, route.file) && (!this.kind || (this.kind === 'api' ? route.api : this.kind === 'other' ? !route.api : false)));
        const pages = this.data.pages.filter((page) => hit(page.path, page.file) && (!this.kind || this.kind === 'pages'));
        const shadowed = state.app?.shadowedPages ?? [];
        const parts = [];
        if (shadowed.length) {
            parts.push(
                h(
                    'div',
                    { class: 'alerts' },
                    shadowed.map((shadow) => h('div', { class: 'alert warn' }, pill('Hidden page', 'warn'), h('span', { class: 'alert-text', text: `The Ktor route GET ${shadow.route} answers before the page ${shadow.page}. Move the route or rename the page.` })))
                )
            );
        }
        if (this.kind !== 'pages') {
            parts.push(
                card(
                    'Ktor routes',
                    { sub: `${routes.length} of ${listed.length}`, flush: true },
                    routes.length
                        ? table(
                              [
                                  { label: 'Method', cell: (route) => methodTag(route.method) },
                                  { label: 'Path', cell: (route) => h('code', { text: route.path }) },
                                  { label: 'Kind', cell: (route) => (route.api ? pill('API', 'info') : pill('other')) },
                                  { label: 'Access', cell: (route) => (route.api ? guardPill(guardFor(route.path, guards, prefixes)) : h('span', { class: 'faint', text: '-' })) },
                                  { label: 'Handler', cell: (route) => (route.file ? sourceLink({ file: route.file, line: route.line, sourcePath: route.sourcePath }) : h('span', { class: 'faint', text: 'unknown' })) }
                              ],
                              routes
                          )
                        : empty('No route matches.')
                )
            );
        }
        if (!this.kind || this.kind === 'pages') {
            parts.push(
                card(
                    'SvelteKit pages',
                    { sub: `${pages.length} of ${this.data.pages.length}`, flush: true },
                    pages.length
                        ? table(
                              [
                                  { label: 'Path', cell: (page) => h('a', { href: page.path, target: '_blank', rel: 'noopener' }, h('code', { text: page.path })) },
                                  { label: 'Access', cell: (page) => guardPill(guardFor(page.path, guards, [])) },
                                  {
                                      label: 'File',
                                      cell: (page) =>
                                          page.sourcePath
                                              ? h('button', { type: 'button', class: 'link-button mono', title: 'Open in your editor', onclick: () => openInEditor(page.sourcePath, 1) }, page.file)
                                              : h('span', { class: 'faint', text: page.file ?? 'from the build' })
                                  }
                              ],
                              pages
                          )
                        : empty(this.data.pages.length ? 'No page matches.' : 'No pages found.', this.data.pages.length ? null : 'Pages are read from frontend/src/routes, or from the build when the sources are not there.')
                )
            );
        }
        parts.push(accessCard(guards));
        this.body.replaceChildren(...parts);
    },
    leave() {
        this.body = null;
    }
});

function accessCard(guards) {
    const app = state.app ?? {};
    if (guards.length === 0 && !app.currentUser && (app.permissions ?? []).length === 0) {
        return card('Access', {}, empty('No sign-in or page guards.', 'Declare who is signed in and which pages need it. The pages and their API calls are then checked on the server.', 'install(Svelte) {\n    currentUser<User> { call -> call.sessions.get<User>() }\n    guards { signedIn("/settings") }\n}'));
    }
    return card(
        'Access',
        {},
        kv([
            ['Current user', app.currentUser ? h('code', { text: app.currentUser }) : 'not declared'],
            ['Login page', app.loginPage ? h('code', { text: app.loginPage }) : 'not set'],
            ['Permissions', (app.permissions ?? []).length ? h('div', { class: 'chips' }, app.permissions.map((name) => h('span', { class: 'chip', text: name }))) : 'none']
        ]),
        guards.length
            ? [
                  h('div', { class: 'section-label', text: 'Page guards' }),
                  table(
                      [
                          { label: 'Page and below', cell: (guard) => h('code', { text: guard.page }) },
                          { label: 'Needs', cell: (guard) => guardPill(guard) }
                      ],
                      guards
                  )
              ]
            : null
    );
}

function flatten(value, prefix, into) {
    if (value !== null && typeof value === 'object' && !Array.isArray(value)) {
        const keys = Object.keys(value);
        if (keys.length === 0 && prefix) into[prefix] = value;
        for (const key of keys) flatten(value[key], prefix ? `${prefix}.${key}` : key, into);
    } else {
        into[prefix] = value;
    }
    return into;
}

function settingValue(value) {
    if (value === null || value === undefined) return h('span', { class: 'faint', text: 'not set' });
    if (typeof value === 'boolean') return pill(value ? 'on' : 'off', value ? 'ok' : '');
    if (Array.isArray(value)) return value.length ? h('div', { class: 'chips' }, value.map((item) => h('span', { class: 'chip', text: String(item) }))) : h('span', { class: 'faint', text: 'none' });
    if (typeof value === 'object') return h('code', { text: JSON.stringify(value) });
    return h('code', { text: String(value) });
}

defineSection({
    id: 'config',
    label: 'Configuration',
    group: 'App',
    intro: 'Every install(Svelte) setting the app runs with. Settings you changed from the default are highlighted.',
    filter: '',
    changedOnly: false,
    mount(container) {
        const search = h('input', {
            class: 'input grow',
            type: 'search',
            placeholder: 'Filter settings',
            'aria-label': 'Filter settings',
            'data-filter': '',
            value: this.filter,
            oninput: (event) => {
                this.filter = event.target.value.toLowerCase();
                this.draw();
            }
        });
        const changed = h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: this.changedOnly, onchange: (event) => ((this.changedOnly = event.target.checked), this.draw()) }), 'Only changed');
        this.count = h('span', { class: 'note' });
        container.append(pageHead(this, h('a', { class: 'btn', href: `${DOCS}/reference/ktor`, target: '_blank', rel: 'noopener', text: 'Reference' }), refreshButton(() => this.refresh())), h('div', { class: 'toolbar' }, search, changed, this.count));
        this.body = body(container);
    },
    async refresh() {
        await loadConfig();
        const config = state.config;
        this.publicConfig = config?.publicConfig ? await getJson('/_ktor-svelte/config.json') : null;
        this.draw();
    },
    draw() {
        if (!this.body) return;
        const config = state.config;
        if (!config) {
            this.body.replaceChildren(empty('The configuration is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const settings = flatten(config.settings, '', {});
        const defaults = flatten(config.defaults, '', {});
        const rows = Object.keys(settings).map((name) => ({ name, value: settings[name], fallback: defaults[name], changed: JSON.stringify(settings[name]) !== JSON.stringify(defaults[name]) }));
        const changedCount = rows.filter((row) => row.changed).length;
        const shown = rows.filter((row) => (!this.changedOnly || row.changed) && (!this.filter || row.name.toLowerCase().includes(this.filter) || JSON.stringify(row.value ?? '').toLowerCase().includes(this.filter)));
        this.count.textContent = `${changedCount} of ${rows.length} changed from the default`;
        const settingsCard = card(
            'Settings',
            { sub: `${shown.length} shown`, flush: true },
            shown.length
                ? table(
                      [
                          { label: 'Setting', cell: (row) => h('span', {}, h('code', { text: row.name }), row.changed ? h('span', {}, ' ', pill('changed', 'warn')) : null) },
                          { label: 'Value', cell: (row) => settingValue(row.value) },
                          { label: 'Default', cell: (row) => (row.changed ? settingValue(row.fallback) : h('span', { class: 'faint', text: 'same' })) }
                      ],
                      shown,
                      (row) => (row.changed ? 'changed' : null)
                  )
                : empty('No setting matches.')
        );
        let publicCard;
        if (!config.publicConfig) {
            publicCard = card('Public config', {}, empty('No public config.', 'Values the frontend reads at runtime, so one build runs in every environment.', 'install(Svelte) {\n    publicConfig(AppConfig(apiUrl = "..."))\n}'));
        } else if (!this.publicConfig?.ok) {
            publicCard = card('Public config', {}, empty('The public config did not load.', 'Check the server log for the exception in publicConfig { }.'));
        } else {
            publicCard = card('Public config', { sub: '/_ktor-svelte/config.json', tools: h('span', { class: 'note', text: 'Try other values in the dev panel of the app' }) }, h('pre', { class: 'code', text: JSON.stringify(this.publicConfig.data, null, 2) }));
        }
        this.body.replaceChildren(settingsCard, publicCard);
    },
    leave() {
        this.body = null;
    }
});

defineSection({
    id: 'environment',
    label: 'Environment',
    group: 'App',
    intro: 'The variables your app declares, then the config, environment variables and system properties it sees. Secrets are hidden.',
    filter: '',
    mount(container) {
        const search = h('input', {
            class: 'input grow',
            type: 'search',
            placeholder: 'Filter by name or value',
            'aria-label': 'Filter the environment',
            'data-filter': '',
            value: this.filter,
            oninput: (event) => {
                this.filter = event.target.value.toLowerCase();
                this.draw();
            }
        });
        container.append(pageHead(this, refreshButton(() => this.refresh())), h('div', { class: 'toolbar' }, search));
        this.body = body(container);
    },
    async refresh() {
        const result = await getJson(`${BASE}/environment`);
        this.data = result.ok ? result.data : null;
        this.draw();
    },
    draw() {
        if (!this.body) return;
        if (!this.data) {
            this.body.replaceChildren(empty('The environment is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const needle = this.filter;
        const hit = (...values) => !needle || values.some((value) => (value ?? '').toLowerCase().includes(needle));
        const declared = (this.data.declared ?? []).filter((variable) => hit(variable.name, variable.description, variable.value));
        let declaredCard;
        if ((this.data.declared ?? []).length === 0) {
            declaredCard = card('Declared variables', {}, empty('The app declares no variables.', 'Read them through environment { } to get a description, a type and a check at startup, and an .env.example that lists them.', 'val config = environment {\n    AppConfig(\n        databaseUrl = string("DATABASE_URL", "JDBC URL of the database"),\n        apiKey = secret("API_KEY", "Key for the mail service"),\n    )\n}'));
        } else {
            declaredCard = card(
                'Declared variables',
                { sub: `${declared.length} of ${this.data.declared.length}`, flush: true },
                declared.length
                    ? table(
                          [
                              { label: 'Variable', cell: (row) => h('div', {}, h('code', { text: row.name }), h('div', { class: 'chips', style: { marginTop: '4px' } }, pill(row.required ? 'required' : 'optional', row.required ? 'info' : ''), row.secret ? pill('secret', 'accent') : null)) },
                              { label: 'Description', cell: (row) => h('div', {}, row.description, h('div', { class: 'faint', text: row.type === 'text' ? '' : row.type })) },
                              {
                                  label: 'Value',
                                  cell: (row) => {
                                      if (row.set) return h('code', { class: row.hidden ? 'muted' : null, title: row.hidden ? 'Hidden because it is a secret' : null, text: row.value });
                                      if (row.default !== undefined) return h('span', {}, h('code', { text: row.default }), h('span', { class: 'faint', text: ' default' }));
                                      return row.required ? pill('missing', 'bad') : h('span', { class: 'faint', text: 'not set' });
                                  }
                              }
                          ],
                          declared
                      )
                    : empty('No declared variable matches.')
            );
        }
        const groups = this.data.groups.map((group) => {
            const rows = group.rows.filter((row) => hit(row.name, row.value));
            return h(
                'details',
                { class: 'group', open: needle ? rows.length > 0 : group.name === 'Config' && rows.length > 0 },
                h('summary', {}, group.name, pill(String(needle ? `${rows.length} of ${group.rows.length}` : group.rows.length))),
                rows.length
                    ? table(
                          [
                              { label: 'Name', cell: (row) => h('code', { text: row.name }) },
                              { label: 'Value', cell: (row) => h('code', { class: row.hidden ? 'muted' : null, title: row.hidden ? 'Hidden because the name or the value looks like a secret' : null, text: row.value }) }
                          ],
                          rows
                      )
                    : h('div', { class: 'loading', text: needle ? 'Nothing matches.' : 'Empty.' })
            );
        });
        this.body.replaceChildren(declaredCard, card('What the app sees', { flush: true }, groups));
    },
    leave() {
        this.body = null;
    }
});

defineSection({
    id: 'database',
    label: 'Database',
    group: 'App',
    intro: 'Which Flyway migrations ran, which are pending, and whether the last one failed.',
    mount(container) {
        container.append(pageHead(this, refreshButton(() => this.refresh())));
        this.body = body(container);
    },
    async refresh() {
        const result = await getJson(`${BASE}/migrations`);
        if (!this.body) return;
        if (!result.ok) {
            this.body.replaceChildren(empty('Migrations are not available.', 'They need the dev panel: dev { panel = true }.'));
            return;
        }
        const data = (state.migrations = result.data);
        updateBadges();
        if (data.tool === null) {
            this.body.replaceChildren(card('Flyway', {}, empty('Flyway is not on the classpath.', 'Add Flyway to version the database schema. Applied and pending migrations then appear here.', 'svelte {\n    utils {\n        flyway()\n    }\n}')));
            return;
        }
        if (data.note) {
            this.body.replaceChildren(card('Flyway', {}, empty('No history to show.', data.note)));
            return;
        }
        if (data.error) {
            this.body.replaceChildren(h('div', { class: 'alerts' }, h('div', { class: 'alert bad' }, pill('Problem', 'bad'), h('span', { class: 'alert-text', text: `Flyway could not read the history: ${data.error}` }))));
            return;
        }
        const migrations = data.migrations ?? [];
        const tiles = h(
            'div',
            { class: 'tiles' },
            tile('Current version', data.current ?? 'none', { note: `${migrations.filter((migration) => migration.applied).length} applied` }),
            tile('Pending', String(data.pending), { tone: data.pending ? 'warn' : 'ok', note: data.pending ? 'run on the next start' : 'up to date' }),
            tile('Last migration', data.failed ? 'Failed' : 'OK', { tone: data.failed ? 'bad' : 'ok' })
        );
        const tone = (migration) => (migration.failed ? 'bad' : migration.applied ? 'ok' : migration.state === 'Pending' ? 'warn' : '');
        this.body.replaceChildren(
            tiles,
            card(
                'Migrations',
                { flush: true, tools: h('span', { class: 'note' }, 'New one from your tables: ', h('code', { text: './gradlew generateMigrations' })) },
                migrations.length
                    ? table(
                          [
                              { label: 'Version', cell: (row) => h('code', { text: row.version ?? 'repeatable' }) },
                              { label: 'Description', cell: (row) => h('span', { title: row.script, text: row.description }) },
                              { label: 'State', cell: (row) => pill(row.state, tone(row)) },
                              { label: 'Installed', nowrap: true, cell: (row) => (row.installedOn ? new Date(row.installedOn).toLocaleString() : '') },
                              { label: 'Took', num: true, cell: (row) => (row.ms !== undefined ? millis(row.ms) : '') }
                          ],
                          [...migrations].reverse()
                      )
                    : empty('No migrations yet.', 'Put them in src/main/resources/db/migration, such as V1__create_tasks.sql.')
            )
        );
    },
    leave() {
        this.body = null;
    }
});

defineSection({
    id: 'emails',
    label: 'Emails',
    group: 'App',
    intro: 'Emails the app sent through application.mailer while in development. They are kept here and not sent.',
    every: 3000,
    selected: null,
    view: 'html',
    mount(container) {
        container.append(
            pageHead(
                this,
                button('Clear', async () => {
                    await post(`${BASE}/emails/clear`);
                    this.selected = null;
                    void this.refresh();
                }),
                refreshButton(() => this.refresh())
            )
        );
        this.body = body(container);
    },
    async refresh() {
        if (!state.config) await loadConfig();
        const result = await loadEmails();
        if (!this.body) return;
        updateBadges();
        if (!result.ok) {
            const settings = settingsOf();
            const reason = !state.config?.developmentMode ? 'Emails are caught only while Ktor runs in development mode.' : settings.dev?.catchEmails === false ? 'dev { catchEmails = false } turned it off.' : 'The dev panel is off.';
            this.body.replaceChildren(card('Caught emails', {}, empty('Emails are not caught.', reason, 'install(Svelte) {\n    dev { catchEmails = true }\n}')));
            return;
        }
        const key = JSON.stringify(state.emails.map((email) => email.id));
        if (key === this.key && this.selected) return;
        this.key = key;
        this.draw();
    },
    draw() {
        const emails = state.emails ?? [];
        if (emails.length === 0) {
            this.body.replaceChildren(card('Caught emails', {}, empty('No emails yet.', 'Emails sent through application.mailer appear here within a few seconds.', 'call.application.mailer.send(\n    Email(to = listOf("ada@example.com"), subject = "Welcome", text = "Hello")\n)')));
            return;
        }
        if (!this.selected || !emails.some((email) => email.id === this.selected)) this.selected = emails[0].id;
        const list = h('div', { class: 'mail-list', role: 'listbox', 'aria-label': 'Emails' });
        for (const email of emails) {
            list.append(
                h(
                    'button',
                    {
                        type: 'button',
                        class: 'mail-item',
                        role: 'option',
                        'aria-selected': String(email.id === this.selected),
                        onclick: () => {
                            this.selected = email.id;
                            this.draw();
                        }
                    },
                    h('span', { class: 'mail-subject', text: email.subject || '(no subject)' }),
                    h('span', { class: 'mail-meta', text: `to ${email.to.join(', ')}` }),
                    h('span', { class: 'mail-meta', text: ago(email.at) })
                )
            );
        }
        const email = emails.find((item) => item.id === this.selected);
        const views = [email.html ? ['html', 'HTML'] : null, email.text ? ['text', 'Text'] : null, email.html ? ['source', 'HTML source'] : null].filter(Boolean);
        if (!views.some(([value]) => value === this.view)) this.view = views[0]?.[0] ?? 'text';
        const tabs = h(
            'div',
            { class: 'segmented', role: 'group', 'aria-label': 'View' },
            views.map(([value, label]) =>
                h('button', {
                    type: 'button',
                    'aria-pressed': String(this.view === value),
                    text: label,
                    onclick: () => {
                        this.view = value;
                        this.draw();
                    }
                })
            )
        );
        let content;
        if (this.view === 'html') content = h('iframe', { class: 'mail-frame', sandbox: '', referrerpolicy: 'no-referrer', title: `Email: ${email.subject}`, srcdoc: email.html });
        else if (this.view === 'source') content = h('pre', { class: 'code mail-text', text: email.html });
        else content = h('pre', { class: 'code mail-text', text: email.text ?? 'This email has no text part.' });
        const view = h(
            'div',
            { class: 'mail-view' },
            h(
                'div',
                { class: 'mail-head' },
                h('h3', { text: email.subject || '(no subject)' }),
                kv([
                    ['From', email.from ?? h('span', { class: 'faint', text: 'the mailer default' })],
                    ['To', email.to.join(', ')],
                    ['Cc', email.cc?.join(', ')],
                    ['Bcc', email.bcc?.join(', ')],
                    ['Reply to', email.replyTo],
                    ['Caught', new Date(email.at).toLocaleString()]
                ])
            ),
            h('div', { class: 'mail-tabs' }, tabs),
            content
        );
        this.body.replaceChildren(h('section', { class: 'card mail', 'aria-label': 'Caught emails' }, list, view));
    },
    leave() {
        this.body = null;
        this.key = null;
    }
});

defineSection({
    id: 'frontend',
    label: 'Frontend',
    group: 'Browser',
    intro: 'Kotlin compile errors, generated TypeScript, languages, themes, icons and every mounted frontend.',
    mount(container) {
        container.append(pageHead(this, refreshButton(() => this.refresh())));
        this.body = body(container);
    },
    async refresh(options) {
        if (!options?.quiet || !state.frontend) {
            const result = await getJson(`${BASE}/frontend`);
            if (result.ok) state.frontend = result.data;
        }
        if (!this.body) return;
        const data = state.frontend;
        if (!data) {
            this.body.replaceChildren(empty('The frontend view is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const filter = this.iconFilter ?? '';
        this.body.replaceChildren(compileCard(data), typeScriptCard(data.typescript), h('div', { class: 'grid two' }, i18nCard(data.i18n), themesCard(data.themes)), iconsCard(data.icons, filter, (value) => ((this.iconFilter = value), this.refresh({ quiet: true }))), frontendsCard(data.frontends));
        const input = this.body.querySelector('[data-icon-filter]');
        if (input && this.iconFocus) {
            input.focus();
            input.setSelectionRange(input.value.length, input.value.length);
        }
    },
    leave() {
        this.body = null;
    }
});

function compileCard(data) {
    const errors = state.compileErrors;
    if (errors.length === 0) {
        return card('Kotlin compile errors', { sub: 'live' }, data.compileErrorsWatched ? h('div', { class: 'empty' }, h('strong', { text: 'No compile errors.' }), h('p', { text: 'Errors appear here and in the browser when a save breaks the build.' })) : empty('Not watched.', 'Compile errors show here while the app runs through the Gradle dev task.', './gradlew svelteDevAll'));
    }
    return card(
        'Kotlin compile errors',
        { sub: `${errors.length}, the app keeps running the last version that compiled` },
        h(
            'div',
            { class: 'alerts' },
            errors.map((error) => h('div', { class: 'alert bad' }, h('div', { class: 'alert-text' }, h('code', { text: `${error.file}:${error.line}:${error.column}` }), h('div', { text: error.message })), button('Copy', () => copyText(`${error.file}:${error.line}:${error.column}`), { small: true })))
        )
    );
}

function typeScriptCard(typescript) {
    if (!typescript?.enabled) return card('Generated TypeScript', {}, empty('TypeScript generation is off.', 'Generates a typed API client and shared types from your routes when the app starts.', 'install(Svelte) {\n    generateTs = true\n}'));
    const runs = typescript.runs ?? [];
    if (runs.length === 0) return card('Generated TypeScript', {}, empty('Not generated yet.', 'The client is written once the app has started.'));
    return card(
        'Generated TypeScript',
        { sub: 'written when the app starts', flush: true },
        table(
            [
                { label: 'Folder', cell: (run) => h('code', { text: run.output }) },
                { label: 'Result', cell: (run) => (run.succeeded ? pill('generated', 'ok') : pill('failed', 'bad')) },
                { label: 'Changed', cell: (run) => (run.problem ? h('span', { class: 'bad-text', text: run.problem }) : run.changed.length ? h('div', { class: 'chips' }, run.changed.map((file) => h('span', { class: 'chip', text: file }))) : h('span', { class: 'faint', text: 'no changes' })) },
                { label: 'At', nowrap: true, cell: (run) => clock(run.at) }
            ],
            runs
        )
    );
}

function i18nCard(i18n) {
    if (!i18n?.locales?.length) return card('Languages', {}, empty('i18n is off.', 'Enable i18n in Gradle for typed messages, plurals and locale formats.', 'svelte {\n    libraries {\n        i18n { }\n    }\n}'));
    return card(
        'Languages',
        { tools: h('a', { href: '#translations', text: 'Translations' }) },
        kv([
            ['Default', i18n.default ? h('code', { text: i18n.default }) : null],
            ['Chosen by', i18n.urlPrefix ? 'a URL prefix, such as /de/about' : 'a cookie and the browser language'],
            ['Languages', h('div', { class: 'chips' }, i18n.locales.map((locale) => h('span', { class: 'chip', text: locale })))]
        ])
    );
}

function themesCard(themes) {
    if (!themes?.names?.length) return card('Themes', {}, empty('No DaisyUI themes.', 'Enable DaisyUI in Gradle for components and typed themes.', 'svelte {\n    libraries {\n        daisyUi { }\n    }\n}'));
    return card(
        'Themes',
        { tools: h('span', { class: 'note', text: 'Edit colors in the dev panel of the app' }) },
        kv([
            ['Default', themes.default ? h('code', { text: themes.default }) : null],
            ['Themes', h('div', { class: 'chips' }, themes.names.map((name) => h('span', { class: 'chip', text: name })))]
        ])
    );
}

function iconsCard(icons, filter, onFilter) {
    if (!icons?.length) return card('Lucide icons', {}, empty('No icons.', 'Enable Lucide in Gradle for a typed LucideIcon enum and an <Icon> component.', 'svelte {\n    libraries {\n        lucide()\n    }\n}'));
    const shown = icons.filter((name) => name.toLowerCase().includes(filter.toLowerCase()));
    const input = h('input', {
        class: 'input',
        type: 'search',
        placeholder: 'Filter icons',
        'aria-label': 'Filter icons',
        'data-icon-filter': '',
        value: filter,
        oninput: (event) => {
            byId.get('frontend').iconFocus = true;
            onFilter(event.target.value);
        },
        onblur: () => (byId.get('frontend').iconFocus = false)
    });
    return card(
        'Lucide icons',
        { sub: `${shown.length} of ${icons.length} icons. Select one to copy its name.`, tools: input },
        h(
            'div',
            { class: 'icons' },
            shown.map((name) => h('button', { type: 'button', class: 'chip icon-name', title: `Copy ${name}`, onclick: () => copyText(name) }, name))
        )
    );
}

function frontendsCard(frontends) {
    return card(
        'Mounted frontends',
        { sub: frontends.length > 1 ? `${frontends.length} frontends` : 'one frontend', flush: true },
        table(
            [
                { label: 'Name', cell: (row) => h('strong', { text: row.name }) },
                { label: 'Prefix', cell: (row) => h('a', { href: row.prefix, target: '_blank', rel: 'noopener' }, h('code', { text: row.prefix })) },
                { label: 'Vite', cell: (row) => (row.devUrl ? h('span', {}, h('code', { text: row.devUrl }), ' ', row.proxied ? pill('proxied', 'ok') : pill('not proxied', 'warn')) : h('span', { class: 'faint', text: 'none' })) },
                { label: 'Build', cell: (row) => (row.files !== null && row.files !== undefined ? `${row.files} files` : pill('no build', 'warn')) }
            ],
            frontends
        )
    );
}

const TRANSLATIONS = `${BASE}/translations`;
const IGNORED_TEXTS_KEY = 'ktor-svelte-dev-ignored-texts';
const KEPT_TEXTS_KEY = 'ktor-svelte-dev-kept-texts';
const MESSAGE_KEY = /^[A-Za-z][A-Za-z0-9_-]*$/;
const SHOWN_MESSAGES = 150;

function readStoredSet(name) {
    try {
        const saved = JSON.parse(localStorage.getItem(name) ?? '[]');
        return new Set(Array.isArray(saved) ? saved : []);
    } catch {
        return new Set();
    }
}

function writeStoredSet(name, set) {
    try {
        localStorage.setItem(name, JSON.stringify([...set]));
    } catch {
        return;
    }
}

async function postJson(path, payload) {
    try {
        const response = await fetch(path, { method: 'POST', headers: { ...DEV_HEADER, 'content-type': 'application/json', accept: 'application/json' }, body: JSON.stringify(payload) });
        const text = await response.text();
        if (!response.ok) return { ok: false, status: response.status, error: text || `The app answered ${response.status}.` };
        return { ok: true, data: text ? JSON.parse(text) : {} };
    } catch {
        return { ok: false, status: 0, error: 'The app did not answer. It may be restarting, try again in a moment.' };
    }
}

function messageFunction(key) {
    return key
        .split(/[-_]/)
        .filter(Boolean)
        .map((part, index) => (index === 0 ? part[0].toLowerCase() + part.slice(1) : part[0].toUpperCase() + part.slice(1)))
        .join('');
}

function closingBrace(text, open) {
    let depth = 0;
    for (let at = open; at < text.length; at++) {
        if (text[at] === '{') depth++;
        else if (text[at] === '}' && --depth === 0) return at;
    }
    return -1;
}

function pluralForms(body) {
    const forms = {};
    let at = 0;
    while (at < body.length) {
        const open = body.indexOf('{', at);
        if (open < 0) return body.slice(at).trim() ? null : forms;
        const close = closingBrace(body, open);
        if (close < 0) return null;
        forms[body.slice(at, open).trim()] = body.slice(open + 1, close);
        at = close + 1;
    }
    return forms;
}

function messageShape(text) {
    const names = new Set();
    const problems = [];
    const walk = (part) => {
        let at = 0;
        while (at < part.length) {
            const open = part.indexOf('{', at);
            if (open < 0) return;
            const close = closingBrace(part, open);
            if (close < 0) {
                problems.push('a { is never closed');
                return;
            }
            const inner = part.slice(open + 1, close);
            const plural = /^\s*([A-Za-z_][A-Za-z0-9_]*)\s*,\s*plural\s*,([\s\S]*)$/.exec(inner);
            if (plural) {
                names.add(plural[1]);
                const forms = pluralForms(plural[2]);
                if (!forms) problems.push(`the plural for {${plural[1]}} cannot be read`);
                else {
                    if (!('other' in forms)) problems.push(`the plural for {${plural[1]}} has no 'other' form`);
                    Object.values(forms).forEach(walk);
                }
            } else if (/^[A-Za-z_][A-Za-z0-9_]*$/.test(inner.trim())) {
                names.add(inner.trim());
            }
            at = close + 1;
        }
    };
    walk(text ?? '');
    return { names: [...names].sort(), problems };
}

function braces(names) {
    return names.length ? names.map((name) => `{${name}}`).join(', ') : 'no parameters';
}

function autosize(area) {
    area.style.height = 'auto';
    area.style.height = `${area.scrollHeight + 2}px`;
}

function plural(count, one, other = `${one}s`) {
    return `${count} ${count === 1 ? one : other}`;
}

defineSection({
    id: 'translations',
    label: 'Translations',
    group: 'Browser',
    intro: 'Every message in every language. Translate, find what is missing, clean up duplicates and unused keys, and turn hardcoded texts into messages.',
    tab: 'all',
    filter: '',
    locale: '',
    limit: SHOWN_MESSAGES,
    drafts: new Map(),
    expanded: new Set(),
    selectedUnused: null,
    scan: null,
    scanKeys: new Map(),
    scanSelected: new Set(),
    showIgnored: false,
    focus: null,
    adding: false,
    mount(container) {
        this.kept = readStoredSet(KEPT_TEXTS_KEY);
        this.ignored = readStoredSet(IGNORED_TEXTS_KEY);
        const search = h('input', {
            class: 'input grow',
            type: 'search',
            placeholder: 'Filter by key or text in any language',
            'aria-label': 'Filter messages',
            'data-filter': '',
            value: this.filter,
            oninput: (event) => {
                this.filter = event.target.value.toLowerCase();
                this.limit = SHOWN_MESSAGES;
                this.draw();
            }
        });
        this.tabs = h('div', { class: 'segmented tx-tabs', role: 'group', 'aria-label': 'Show' });
        this.localeSelect = h('select', {
            class: 'input',
            'aria-label': 'Language',
            onchange: (event) => {
                this.locale = event.target.value;
                this.draw();
            }
        });
        this.newButton = button('New message', () => {
            this.adding = !this.adding;
            this.focus = null;
            this.draw();
            this.body.querySelector('[data-new-key]')?.focus();
        });
        container.append(pageHead(this, this.newButton, refreshButton(() => this.refresh())), h('div', { class: 'toolbar' }, search, this.localeSelect), h('div', { class: 'toolbar' }, this.tabs));
        this.body = body(container);
        this.bar = h('div', { class: 'tx-bar', hidden: true, role: 'region', 'aria-label': 'Unsaved translations' });
        container.append(this.bar);
        this.onKey = (event) => {
            if ((event.ctrlKey || event.metaKey) && event.key.toLowerCase() === 's') {
                event.preventDefault();
                void this.saveDrafts();
            }
        };
        this.onUnload = (event) => {
            if (this.drafts.size === 0) return;
            event.preventDefault();
            event.returnValue = '';
        };
        document.addEventListener('keydown', this.onKey);
        window.addEventListener('beforeunload', this.onUnload);
        this.updateBar();
    },
    async refresh(options) {
        const result = await getJson(TRANSLATIONS);
        if (result.ok) {
            this.data = state.translations = result.data;
        } else if (!this.data) {
            this.data = null;
        }
        if (this.tab === 'extract' && this.data?.ready && (!this.scan || !options?.quiet)) await this.loadScan();
        updateBadges();
        this.draw();
    },
    async loadScan() {
        const result = await fetch(`${TRANSLATIONS}/scan`, { headers: { accept: 'application/json' }, cache: 'no-store' }).catch(() => null);
        if (!result?.ok) {
            this.scan = { error: result ? await result.text() : 'The app did not answer.' };
            return;
        }
        const scan = await result.json();
        const previous = this.scanKeys;
        this.scanKeys = new Map();
        this.scanSelected = new Set();
        for (const candidate of scan.candidates) {
            candidate.id = `${candidate.file}:${candidate.start}:${candidate.original}`;
            candidate.ignoreId = `${candidate.file}|${candidate.original}`;
            this.scanKeys.set(candidate.id, previous.get(candidate.id) ?? candidate.key);
            if (!this.ignored.has(candidate.ignoreId)) this.scanSelected.add(candidate.id);
        }
        this.scan = scan;
    },
    leave() {
        document.removeEventListener('keydown', this.onKey);
        window.removeEventListener('beforeunload', this.onUnload);
        this.body = null;
    },
    draftId(key, locale) {
        return `${key}\u0000${locale}`;
    },
    saved(message, locale) {
        return message.values[locale] ?? null;
    },
    value(message, locale) {
        const id = this.draftId(message.key, locale);
        return this.drafts.has(id) ? this.drafts.get(id) : this.saved(message, locale);
    },
    keptId(key, locale) {
        return `${locale}:${key}`;
    },
    cellState(message, locale) {
        const reference = this.data.default;
        const value = this.value(message, locale);
        const base = this.value(message, reference);
        const missing = value === null || value.trim() === '';
        const kept = this.kept.has(this.keptId(message.key, locale));
        const same = locale !== reference && !missing && base !== null && value === base && !kept;
        const shape = missing ? { names: [], problems: [] } : messageShape(value);
        const baseShape = base === null ? null : messageShape(base);
        const mismatch = locale !== reference && !missing && baseShape !== null && shape.names.join() !== baseShape.names.join();
        const problem = shape.problems[0] ?? null;
        const draft = this.drafts.has(this.draftId(message.key, locale));
        let note = '';
        if (problem) note = `Broken: ${problem}`;
        else if (mismatch) note = `Uses ${braces(shape.names)}, ${reference} uses ${braces(baseShape.names)}`;
        else if (missing) note = locale === reference ? 'Missing in the default language' : 'Missing';
        else if (same) note = `Same as ${reference}`;
        return { value, missing, same, kept, mismatch, problem, draft, note, bad: Boolean(problem || mismatch) };
    },
    analyze() {
        const { locales, default: reference } = this.data;
        const rows = this.data.messages.map((message) => {
            const states = Object.fromEntries(locales.map((locale) => [locale, this.cellState(message, locale)]));
            return {
                message,
                states,
                missing: locales.filter((locale) => states[locale].missing),
                same: locales.filter((locale) => states[locale].same),
                bad: locales.filter((locale) => states[locale].bad),
                orphan: message.values[reference] === null || message.values[reference] === undefined,
                invalid: !message.valid,
                unused: !message.used
            };
        });
        const byText = new Map();
        for (const row of rows) {
            const text = this.value(row.message, reference)?.trim();
            if (!text) continue;
            if (!byText.has(text)) byText.set(text, []);
            byText.get(text).push(row);
        }
        const duplicates = [...byText.entries()].filter(([, group]) => group.length > 1).map(([text, group]) => ({ text, rows: group }));
        const total = rows.filter((row) => !row.orphan).length;
        const progress = locales.map((locale) => {
            const relevant = rows.filter((row) => !row.orphan);
            const missing = relevant.filter((row) => row.states[locale].missing).length;
            const same = relevant.filter((row) => row.states[locale].same).length;
            const done = total - missing - same;
            return { locale, missing, same, done, total, share: total ? done / total : 1 };
        });
        return {
            rows,
            duplicates,
            progress,
            missing: rows.filter((row) => row.missing.length),
            untranslated: rows.filter((row) => row.same.length),
            problems: rows.filter((row) => row.bad.length || row.orphan || row.invalid),
            unused: rows.filter((row) => row.unused && !row.orphan)
        };
    },
    matches(row) {
        if (!this.filter) return true;
        const needle = this.filter;
        return row.message.key.toLowerCase().includes(needle) || this.data.locales.some((locale) => (this.value(row.message, locale) ?? '').toLowerCase().includes(needle));
    },
    drawTabs(analysis) {
        const counts = {
            all: analysis.rows.length,
            missing: analysis.missing.length,
            untranslated: analysis.untranslated.length,
            problems: analysis.problems.length,
            duplicates: analysis.duplicates.length,
            unused: analysis.unused.length,
            extract: this.scan?.candidates ? this.scan.candidates.filter((candidate) => !this.ignored.has(candidate.ignoreId)).length : null
        };
        const labels = [
            ['all', 'All'],
            ['missing', 'Missing'],
            ['untranslated', 'Not translated'],
            ['problems', 'Problems'],
            ['duplicates', 'Duplicates'],
            ['unused', 'Unused'],
            ['extract', 'Extract texts']
        ];
        this.tabs.replaceChildren(
            ...labels.map(([value, label]) =>
                h(
                    'button',
                    {
                        type: 'button',
                        'aria-pressed': String(this.tab === value && !this.focus),
                        onclick: async () => {
                            this.tab = value;
                            this.focus = null;
                            this.limit = SHOWN_MESSAGES;
                            this.draw();
                            if (value === 'extract' && !this.scan) {
                                await this.loadScan();
                                this.draw();
                            }
                        }
                    },
                    label,
                    counts[value] === null || counts[value] === undefined ? null : h('span', { class: `tx-count ${value !== 'all' && value !== 'extract' && counts[value] ? (value === 'missing' || value === 'problems' ? 'bad' : 'warn') : ''}`.trim(), text: String(counts[value]) })
                )
            )
        );
        const showLocale = this.tab === 'missing' || this.tab === 'untranslated' || this.tab === 'all';
        this.localeSelect.hidden = !showLocale || this.data.locales.length < 2 || Boolean(this.focus);
        const others = this.data.locales.filter((locale) => locale !== this.data.default);
        if (this.locale && !others.includes(this.locale)) this.locale = '';
        this.localeSelect.replaceChildren(h('option', { value: '', text: 'Every language' }), ...others.map((locale) => h('option', { value: locale, text: locale })));
        this.localeSelect.value = this.locale;
    },
    draw() {
        if (!this.body) return;
        const data = this.data;
        if (!data) {
            this.tabs.replaceChildren();
            this.localeSelect.hidden = true;
            this.body.replaceChildren(empty('Translations are not available.', 'They need the dev panel: dev { panel = true }.'));
            return;
        }
        if (!data.enabled) {
            this.tabs.replaceChildren();
            this.localeSelect.hidden = true;
            this.newButton.hidden = true;
            this.body.replaceChildren(card('Translations', {}, empty('i18n is off.', 'Turn it on in Gradle to get typed messages in Svelte and Kotlin, and to manage them here.', 'svelte {\n    libraries {\n        i18n {\n            locales("en", "de")\n        }\n    }\n}')));
            return;
        }
        if (!data.ready) {
            this.tabs.replaceChildren();
            this.localeSelect.hidden = true;
            this.newButton.hidden = true;
            this.body.replaceChildren(card('Translations', {}, empty('The app does not know where the frontend is.', 'Start it through Gradle, so it can read and write the message files.', './gradlew svelteDevAll')));
            return;
        }
        this.newButton.hidden = false;
        const analysis = (this.analysis = this.analyze());
        this.drawTabs(analysis);
        const parts = [this.fileAlerts()];
        if (this.focus) {
            parts.push(this.focusView());
        } else {
            if (this.adding) parts.push(this.newMessageCard());
            if (this.tab !== 'extract') parts.push(this.progressTiles(analysis.progress));
            if (this.tab === 'all') parts.push(this.messagesCard(analysis.rows.filter((row) => this.matches(row)), 'Messages', `${data.directory}, compared with ${data.default}`, null, this.visibleLocales()));
            if (this.tab === 'missing') parts.push(this.missingCard(analysis));
            if (this.tab === 'untranslated') parts.push(this.untranslatedCard(analysis));
            if (this.tab === 'problems') parts.push(this.problemsCard(analysis));
            if (this.tab === 'duplicates') parts.push(this.duplicatesCard(analysis));
            if (this.tab === 'unused') parts.push(this.unusedCard(analysis));
            if (this.tab === 'extract') parts.push(this.extractView());
        }
        this.body.replaceChildren(...parts.flat().filter(Boolean));
        for (const area of this.body.querySelectorAll('textarea.tx-input')) autosize(area);
        this.updateBar();
    },
    fileAlerts() {
        const problems = (this.data.files ?? []).filter((file) => file.problem || !file.exists);
        if (problems.length === 0) return null;
        return h(
            'div',
            { class: 'alerts' },
            problems.map((file) => h('div', { class: 'alert bad' }, pill('File', 'bad'), h('span', { class: 'alert-text' }, h('code', { text: file.file }), ` ${file.problem ?? 'does not exist yet. Saving a translation creates it.'}`)))
        );
    },
    progressTiles(progress) {
        return h(
            'div',
            { class: 'tx-progress' },
            progress.map((entry) => {
                const isDefault = entry.locale === this.data.default;
                const tone = entry.missing ? 'bad' : entry.same ? 'warn' : 'ok';
                const open = entry.missing + entry.same;
                return h(
                    'div',
                    { class: `tile ${tone}` },
                    h('div', { class: 'tile-label' }, h('span', { text: entry.locale }), isDefault ? pill('default', 'accent') : null),
                    h('div', { class: 'tile-value', text: isDefault ? plural(entry.total, 'message') : `${Math.floor(entry.share * 100)}%` }),
                    h('div', { class: 'meter tx-meter' }, h('span', { style: { width: `${entry.share * 100}%` } })),
                    h('div', { class: 'tile-note', text: open ? [entry.missing ? `${entry.missing} missing` : '', entry.same ? `${entry.same} not translated` : ''].filter(Boolean).join(', ') : 'complete' }),
                    !isDefault && open ? h('div', { class: 'tx-tile-action' }, button('Translate', () => this.startFocus(entry.locale), { small: true, tone: 'primary', title: `Go through the open ${entry.locale} texts one by one` })) : null
                );
            })
        );
    },
    shown(rows) {
        const visible = rows.slice(0, this.limit);
        const more = rows.length > visible.length ? h('div', { class: 'tx-more' }, button(`Show ${Math.min(SHOWN_MESSAGES, rows.length - visible.length)} more of ${rows.length - visible.length}`, () => ((this.limit += SHOWN_MESSAGES), this.draw()), { small: true })) : null;
        return { visible, more };
    },
    messagesCard(rows, title, sub, tools, locales = this.data.locales) {
        if (rows.length === 0) return card(title, { sub, tools }, empty(this.filter ? 'No message matches the filter.' : 'Nothing here.', this.filter ? null : 'Everything in this view is in order.'));
        const { visible, more } = this.shown(rows);
        const head = h('tr', {}, h('th', { scope: 'col', text: 'Key' }), locales.map((locale) => h('th', { scope: 'col' }, locale, locale === this.data.default ? h('span', { class: 'faint', text: ' default' }) : null)));
        const bodyRows = visible.flatMap((row) => this.messageRows(row, locales));
        return card(title, { sub: `${sub}. ${visible.length} of ${rows.length} shown`, tools, flush: true }, h('div', { class: 'table-wrap' }, h('table', { class: 'tx-table' }, h('thead', {}, head), h('tbody', {}, bodyRows))), more);
    },
    messageRows(row, locales) {
        const message = row.message;
        const open = this.expanded.has(message.key);
        const key = h(
            'td',
            { class: 'tx-key' },
            h('button', { type: 'button', class: 'link-button', 'aria-expanded': String(open), title: 'Show uses, rename or delete', onclick: () => (open ? this.expanded.delete(message.key) : this.expanded.add(message.key), this.draw()) }, message.key),
            h('span', { class: 'tx-fn', text: `m.${message.function}()` }),
            h(
                'span',
                { class: 'chips tx-flags' },
                message.usageCount ? pill(plural(message.usageCount, 'use'), '') : row.unused ? pill('unused', 'warn') : pill('used by name', ''),
                row.orphan ? pill(`not in ${this.data.default}`, 'bad') : null,
                row.invalid ? pill('invalid key', 'bad') : null
            )
        );
        const tr = h('tr', { 'data-key': message.key }, key, locales.map((locale) => this.editorCell(message, locale)));
        if (!open) return [tr];
        return [tr, h('tr', { class: 'tx-detail' }, h('td', { colspan: String(locales.length + 1) }, this.detail(row)))];
    },
    editorCell(message, locale) {
        const cell = h('td', { class: 'tx-cell' });
        const area = h('textarea', {
            class: 'tx-input',
            rows: '1',
            spellcheck: 'true',
            lang: locale,
            'aria-label': `${message.key} in ${locale}`,
            placeholder: locale === this.data.default ? 'Text in the default language' : this.value(message, this.data.default) ?? '',
            value: this.value(message, locale) ?? '',
            oninput: (event) => {
                this.setDraft(message, locale, event.target.value);
                autosize(event.target);
                this.updateRow(cell.closest('tr'), message);
            },
            onkeydown: (event) => {
                if (event.key === 'Escape') {
                    this.drafts.delete(this.draftId(message.key, locale));
                    event.target.value = this.saved(message, locale) ?? '';
                    autosize(event.target);
                    this.updateRow(cell.closest('tr'), message);
                }
            }
        });
        const note = h('div', { class: 'tx-note' });
        cell.append(area, note);
        cell.dataset.locale = locale;
        this.paintCell(cell, message, locale);
        return cell;
    },
    paintCell(cell, message, locale) {
        const status = this.cellState(message, locale);
        cell.classList.toggle('is-missing', status.missing);
        cell.classList.toggle('is-same', status.same);
        cell.classList.toggle('is-bad', status.bad);
        cell.classList.toggle('is-draft', status.draft);
        const note = cell.querySelector('.tx-note');
        note.replaceChildren();
        if (status.note) note.append(status.note);
        if (status.same) {
            note.append(' ', h('button', { type: 'button', class: 'link-button', title: 'This text is the same in both languages on purpose', onclick: () => this.keep(message.key, locale) }, 'Keep'));
        }
        if (status.missing && locale !== this.data.default && this.value(message, this.data.default)) {
            note.append(' ', h('button', { type: 'button', class: 'link-button', title: `Copy the ${this.data.default} text as a start`, onclick: () => this.fillFromDefault(cell, message, locale) }, `Use ${this.data.default}`));
        }
    },
    updateRow(tr, message) {
        if (!tr) return;
        for (const cell of tr.querySelectorAll('.tx-cell')) this.paintCell(cell, message, cell.dataset.locale);
        this.updateBar();
    },
    fillFromDefault(cell, message, locale) {
        const text = this.value(message, this.data.default) ?? '';
        this.setDraft(message, locale, text);
        const area = cell.querySelector('textarea');
        area.value = text;
        autosize(area);
        this.updateRow(cell.closest('tr'), message);
        area.focus();
        area.select();
    },
    keep(key, locale) {
        this.kept.add(this.keptId(key, locale));
        writeStoredSet(KEPT_TEXTS_KEY, this.kept);
        toast('Marked as the same on purpose in this browser');
        this.draw();
    },
    setDraft(message, locale, text) {
        const id = this.draftId(message.key, locale);
        if (text === (this.saved(message, locale) ?? '')) this.drafts.delete(id);
        else this.drafts.set(id, text);
    },
    detail(row) {
        const message = row.message;
        const rename = h('input', { class: 'input sm mono', value: message.key, 'aria-label': `New key for ${message.key}`, spellcheck: 'false' });
        const renameButton = button('Rename', () => this.rename(message.key, rename.value.trim()), { small: true, title: 'Renames the key in every file and the m. calls in your code' });
        return h(
            'div',
            { class: 'tx-detail-body' },
            h(
                'div',
                {},
                h('div', { class: 'section-label', text: message.usageCount ? `Used in ${plural(message.usageCount, 'place')}` : 'Uses' }),
                message.usages.length
                    ? h(
                          'ul',
                          { class: 'tx-usages' },
                          message.usages.map((usage) => h('li', {}, h('button', { type: 'button', class: 'link-button mono', title: 'Open in your editor', onclick: () => openInEditor(usage.path, usage.line) }, `${usage.file}:${usage.line}`))),
                          message.usageCount > message.usages.length ? h('li', { class: 'faint', text: `and ${message.usageCount - message.usages.length} more` }) : null
                      )
                    : h('p', { class: 'note', text: row.unused ? 'Nothing calls it and no source names its key.' : `No m.${message.function}() call, but its name appears in the code, so it counts as used.` })
            ),
            h(
                'div',
                {},
                h('div', { class: 'section-label', text: 'Actions' }),
                h('div', { class: 'tx-actions' }, button('Copy call', () => copyText(this.callFor(message)), { small: true, title: 'Copy the Svelte expression' }), rename, renameButton, button('Delete', () => this.remove([message.key]), { small: true, tone: 'danger' }))
            )
        );
    },
    callFor(message) {
        const names = messageShape(this.value(message, this.data.default) ?? '').names;
        return `{m.${message.function}(${names.length ? `{ ${names.join(', ')} }` : ''})}`;
    },
    missingCard(analysis) {
        const rows = analysis.missing.filter((row) => (!this.locale || row.missing.includes(this.locale)) && this.matches(row));
        const locale = this.locale;
        const fillable = rows.filter((row) => this.value(row.message, this.data.default));
        const tools = [
            fillable.length
                ? button(`Fill ${fillable.length} with ${this.data.default}`, () => {
                      for (const row of fillable) for (const target of row.missing) if (target !== this.data.default && (!locale || target === locale)) this.setDraft(row.message, target, this.value(row.message, this.data.default));
                      this.draw();
                  }, { small: true, title: `Copies the ${this.data.default} text, so the build passes. They then show as not translated.` })
                : null,
            this.exchangeTools(rows)
        ];
        return this.messagesCard(rows, 'Missing translations', 'An empty or absent text fails the build', tools, this.visibleLocales());
    },
    untranslatedCard(analysis) {
        const rows = analysis.untranslated.filter((row) => (!this.locale || row.same.includes(this.locale)) && this.matches(row));
        return this.messagesCard(rows, 'Not translated', `Texts that are still the same as in ${this.data.default}. Keep marks a text as the same on purpose`, this.exchangeTools(rows), this.visibleLocales());
    },
    visibleLocales() {
        if (!this.locale) return this.data.locales;
        return [this.data.default, this.locale];
    },
    exchangeTools(rows) {
        const locale = this.locale;
        if (!locale) return h('span', { class: 'note', text: 'Pick a language to copy or paste texts for a translator' });
        const open = rows.filter((row) => this.cellState(row.message, locale).missing || this.cellState(row.message, locale).same);
        return [
            button('Copy as JSON', () => copyText(JSON.stringify(Object.fromEntries(open.map((row) => [row.message.key, this.value(row.message, this.data.default) ?? ''])), null, 2)), { small: true, title: `The ${this.data.default} texts of these messages, for a translator or a translation tool` }),
            button('Paste translations', () => this.pasteDialog(locale), { small: true, title: `Paste a JSON object with ${locale} texts by key` })
        ];
    },
    pasteDialog(locale) {
        const area = h('textarea', { class: 'input tx-paste', rows: '10', placeholder: '{\n  "some-key": "translated text"\n}', 'aria-label': 'Translations as JSON' });
        const result = h('p', { class: 'note' });
        const dialog = h(
            'dialog',
            { class: 'tx-dialog', 'aria-label': `Paste ${locale} translations` },
            h('h2', { text: `Paste ${locale} translations` }),
            h('p', { class: 'note', text: 'A JSON object with keys and texts, such as what Copy as JSON gives, translated. Each text becomes an unsaved change you can check before saving.' }),
            area,
            result,
            h(
                'div',
                { class: 'tx-actions end' },
                button('Cancel', () => dialog.close(), { small: true }),
                button('Apply', () => {
                    let parsed;
                    try {
                        parsed = JSON.parse(area.value);
                    } catch (error) {
                        result.textContent = `That is not JSON: ${error.message}`;
                        return;
                    }
                    if (!parsed || typeof parsed !== 'object' || Array.isArray(parsed)) {
                        result.textContent = 'Paste one JSON object with keys and texts.';
                        return;
                    }
                    const known = new Map(this.data.messages.map((message) => [message.key, message]));
                    let applied = 0;
                    const unknown = [];
                    for (const [key, text] of Object.entries(parsed)) {
                        const message = known.get(key);
                        if (!message || typeof text !== 'string') unknown.push(key);
                        else {
                            this.setDraft(message, locale, text);
                            applied++;
                        }
                    }
                    dialog.close();
                    toast(`${plural(applied, 'text')} applied${unknown.length ? `, ${unknown.length} unknown key${unknown.length === 1 ? '' : 's'} skipped` : ''}`);
                    this.draw();
                }, { small: true, tone: 'primary' })
            )
        );
        dialog.addEventListener('close', () => dialog.remove());
        document.body.append(dialog);
        dialog.showModal();
        area.focus();
    },
    problemsCard(analysis) {
        const rows = analysis.problems.filter((row) => this.matches(row));
        const orphans = rows.filter((row) => row.orphan);
        const tools = orphans.length ? button(`Delete ${plural(orphans.length, 'key')} missing in ${this.data.default}`, () => this.remove(orphans.map((row) => row.message.key)), { small: true, tone: 'danger' }) : null;
        return this.messagesCard(rows, 'Problems', 'Parameters that differ from the default language, broken plurals, invalid keys and keys only some files have. Each of these fails the build', tools);
    },
    duplicatesCard(analysis) {
        const groups = analysis.duplicates.filter((group) => group.text.toLowerCase().includes(this.filter) || group.rows.some((row) => this.matches(row)));
        if (groups.length === 0) return card('Duplicates', {}, empty(this.filter ? 'No duplicate matches the filter.' : 'No duplicates.', this.filter ? null : `No two keys hold the same ${this.data.default} text.`));
        return card(
            'Duplicates',
            { sub: `${plural(groups.length, 'text')} held by more than one key. Merging keeps one key, points every m. call at it and deletes the others`, flush: true },
            groups.map((group) => {
                const sorted = [...group.rows].sort((a, b) => b.message.usageCount - a.message.usageCount || a.message.key.length - b.message.key.length);
                const name = `keep-${group.text}`;
                const choices = sorted.map((row, index) =>
                    h(
                        'label',
                        { class: 'check tx-choice' },
                        h('input', { type: 'radio', name, value: row.message.key, checked: index === 0 }),
                        h('code', { text: row.message.key }),
                        h('span', { class: 'faint', text: row.message.usageCount ? plural(row.message.usageCount, 'use') : 'unused' }),
                        this.data.locales
                            .filter((locale) => locale !== this.data.default)
                            .map((locale) => {
                                const text = this.value(row.message, locale);
                                return h('span', { class: 'chip', title: locale, text: `${locale}: ${text ?? 'missing'}` });
                            })
                    )
                );
                const merge = button('Merge', () => {
                    const into = this.body.querySelector(`input[name="${CSS.escape(name)}"]:checked`)?.value;
                    if (into) void this.merge(into, sorted.map((row) => row.message.key));
                }, { small: true });
                return h('div', { class: 'tx-group' }, h('div', { class: 'tx-group-head' }, h('strong', { text: `"${group.text}"` }), merge), h('div', { class: 'tx-choices' }, choices));
            })
        );
    },
    unusedCard(analysis) {
        const rows = analysis.unused.filter((row) => this.matches(row));
        if (!this.selectedUnused) this.selectedUnused = new Set(rows.map((row) => row.message.key));
        if (rows.length === 0) return card('Unused messages', {}, empty(this.filter ? 'No unused message matches the filter.' : 'Every message is used.', this.filter ? null : 'Nothing to clean up.'));
        const selected = rows.filter((row) => this.selectedUnused.has(row.message.key));
        const all = h('input', {
            type: 'checkbox',
            'aria-label': 'Select all',
            checked: selected.length === rows.length,
            onchange: (event) => {
                for (const row of rows) event.target.checked ? this.selectedUnused.add(row.message.key) : this.selectedUnused.delete(row.message.key);
                this.draw();
            }
        });
        return card(
            'Unused messages',
            {
                sub: 'Nothing calls their function and no source names their key, the same check as ./gradlew svelteVerifyMessages',
                tools: button(`Delete ${selected.length} selected`, () => this.remove(selected.map((row) => row.message.key)), { small: true, tone: 'danger', disabled: selected.length === 0 }),
                flush: true
            },
            table(
                [
                    {
                        label: '',
                        cell: (row) =>
                            h('input', {
                                type: 'checkbox',
                                'aria-label': `Select ${row.message.key}`,
                                checked: this.selectedUnused.has(row.message.key),
                                onchange: (event) => {
                                    event.target.checked ? this.selectedUnused.add(row.message.key) : this.selectedUnused.delete(row.message.key);
                                    this.draw();
                                }
                            })
                    },
                    { label: 'Key', cell: (row) => h('code', { text: row.message.key }) },
                    { label: this.data.default, cell: (row) => this.value(row.message, this.data.default) ?? '' },
                    { label: '', cell: (row) => button('Delete', () => this.remove([row.message.key]), { small: true }) }
                ],
                rows
            ),
            h('div', { class: 'tx-select-all' }, h('label', { class: 'check' }, all, 'Select all'))
        );
    },
    newMessageCard() {
        const locales = this.data.locales;
        const keyInput = h('input', { class: 'input mono', placeholder: 'settings-title', 'aria-label': 'Key', 'data-new-key': '', spellcheck: 'false' });
        const hint = h('p', { class: 'note' });
        const fields = Object.fromEntries(locales.map((locale) => [locale, h('textarea', { class: 'input tx-input', rows: '1', lang: locale, 'aria-label': `Text in ${locale}`, placeholder: locale === this.data.default ? 'Required' : `Leave empty to start with the ${this.data.default} text` })]));
        const check = () => {
            const key = keyInput.value.trim();
            const existing = this.data.messages.find((message) => message.key === key || message.function === messageFunction(key || ' '));
            if (!key) hint.textContent = 'Each key becomes a function: settings-title is m.settingsTitle().';
            else if (!MESSAGE_KEY.test(key)) hint.textContent = 'Start with a letter, then letters, digits, - and _.';
            else if (existing) hint.textContent = `${existing.key} already generates m.${existing.function}().`;
            else hint.textContent = `Becomes m.${messageFunction(key)}().`;
            return key && MESSAGE_KEY.test(key) && !existing;
        };
        keyInput.addEventListener('input', check);
        check();
        const add = async () => {
            if (!check()) return keyInput.focus();
            const values = Object.fromEntries(locales.map((locale) => [locale, fields[locale].value]));
            if (!values[this.data.default].trim()) return fields[this.data.default].focus();
            const result = await postJson(`${TRANSLATIONS}/add`, { key: keyInput.value.trim(), values });
            if (!result.ok) return toast(result.error);
            toast(`Added ${keyInput.value.trim()}`);
            await copyText(`{m.${messageFunction(keyInput.value.trim())}()}`);
            this.adding = false;
            this.filter = '';
            await this.refresh();
        };
        return card(
            'New message',
            { sub: 'Added to every language file. The call is copied once it is added', tools: button('Close', () => ((this.adding = false), this.draw()), { small: true, tone: 'ghost' }) },
            h('div', { class: 'tx-new' }, h('label', { class: 'tx-field' }, h('span', { text: 'Key' }), keyInput, hint), locales.map((locale) => h('label', { class: 'tx-field' }, h('span', { text: locale }), fields[locale]))),
            h('div', { class: 'tx-actions' }, button('Add message', add, { tone: 'primary' }))
        );
    },
    startFocus(locale) {
        const queue = this.analysis.rows.filter((row) => !row.orphan && (row.states[locale].missing || row.states[locale].same) && this.matches(row)).map((row) => row.message.key);
        if (queue.length === 0) return toast(`Nothing open in ${locale}`);
        this.focus = { locale, queue, index: 0, done: 0 };
        this.adding = false;
        this.draw();
    },
    focusView() {
        const { locale, queue, index } = this.focus;
        const reference = this.data.default;
        const exit = button('Back to the list', () => ((this.focus = null), this.draw()), { small: true });
        if (index >= queue.length) {
            return card(`Translating to ${locale}`, { tools: exit }, empty('You went through every open text.', this.drafts.size ? `${plural(this.drafts.size, 'change')} not saved yet.` : 'Nothing left to save.', null, this.drafts.size ? button('Save all', () => this.saveDrafts(), { tone: 'primary' }) : null));
        }
        const message = this.data.messages.find((item) => item.key === queue[index]);
        const source = this.value(message, reference) ?? '';
        const current = this.value(message, locale);
        const status = this.cellState(message, locale);
        const area = h('textarea', { class: 'input tx-input tx-focus-input', lang: locale, 'aria-label': `${message.key} in ${locale}`, spellcheck: 'true' });
        const drafted = this.drafts.has(this.draftId(message.key, locale));
        area.value = drafted ? current : status.same ? '' : current ?? '';
        area.placeholder = source;
        const shapeNote = h('p', { class: 'note' });
        const wanted = messageShape(source).names;
        const check = () => {
            const names = messageShape(area.value).names;
            const missing = wanted.filter((name) => !names.includes(name));
            const extra = names.filter((name) => !wanted.includes(name));
            shapeNote.className = missing.length || extra.length ? 'note bad-text' : 'note';
            shapeNote.textContent = !area.value ? (wanted.length ? `Keep the parameters: ${braces(wanted)}` : '') : missing.length || extra.length ? `${missing.length ? `Missing ${braces(missing)}. ` : ''}${extra.length ? `Unknown ${braces(extra)}.` : ''}` : '';
        };
        const move = (step) => {
            this.focus.index = Math.max(0, Math.min(queue.length, this.focus.index + step));
            this.draw();
            this.body.querySelector('.tx-focus-input')?.focus();
        };
        const next = () => move(1);
        area.addEventListener('input', () => {
            if (area.value.trim()) this.setDraft(message, locale, area.value);
            else this.drafts.delete(this.draftId(message.key, locale));
            this.updateBar();
            check();
            autosize(area);
        });
        area.addEventListener('keydown', (event) => {
            if (event.key === 'Enter' && !event.shiftKey) {
                event.preventDefault();
                next();
            } else if (event.key === 'Escape') {
                this.focus = null;
                this.draw();
            }
        });
        check();
        setTimeout(() => {
            area.focus();
            autosize(area);
        });
        return h(
            'div',
            { class: 'tx-focus' },
            card(
                `Translating to ${locale}`,
                { sub: `${index + 1} of ${queue.length}`, tools: exit },
                h('div', { class: 'meter' }, h('span', { style: { width: `${(index / queue.length) * 100}%` } })),
                h('div', { class: 'tx-focus-key' }, h('code', { text: message.key }), status.missing ? pill('missing', 'bad') : pill(`same as ${reference}`, 'warn'), message.usages.slice(0, 3).map((usage) => h('button', { type: 'button', class: 'link-button mono faint', title: 'Open in your editor', onclick: () => openInEditor(usage.path, usage.line) }, `${usage.file}:${usage.line}`))),
                h('div', { class: 'section-label', text: reference }),
                h('div', { class: 'tx-source', lang: reference, text: source }),
                h('div', { class: 'section-label', text: locale }),
                area,
                shapeNote,
                h(
                    'div',
                    { class: 'tx-actions' },
                    button('Previous', () => move(-1), { small: true, disabled: index === 0 }),
                    button('Skip', () => move(1), { small: true }),
                    status.same ? button('Keep as is', () => (this.kept.add(this.keptId(message.key, locale)), writeStoredSet(KEPT_TEXTS_KEY, this.kept), move(1)), { small: true, title: 'The same text on purpose' }) : null,
                    button('Use as is', () => {
                        area.value = source;
                        area.dispatchEvent(new Event('input'));
                        area.focus();
                    }, { small: true, title: `Start from the ${reference} text` }),
                    h('span', { class: 'tx-spacer' }),
                    h('span', { class: 'note' }, h('span', { class: 'kbd', text: 'Enter' }), ' next, ', h('span', { class: 'kbd', text: 'Shift+Enter' }), ' new line'),
                    button('Next', next, { small: true, tone: 'primary' })
                )
            )
        );
    },
    extractView() {
        const scan = this.scan;
        if (!scan) return card('Hardcoded texts', {}, loading());
        if (scan.error) return card('Hardcoded texts', {}, empty('The scan failed.', scan.error));
        const reference = new Map(this.data.messages.map((message) => [message.key, this.value(message, this.data.default)]));
        const functions = new Map(this.data.messages.map((message) => [message.function, message.key]));
        const candidates = scan.candidates.filter((candidate) => (this.showIgnored || !this.ignored.has(candidate.ignoreId)) && (!this.filter || [candidate.message, candidate.file, this.scanKeys.get(candidate.id)].some((value) => value.toLowerCase().includes(this.filter))));
        const selected = scan.candidates.filter((candidate) => this.scanSelected.has(candidate.id) && !this.ignored.has(candidate.ignoreId));
        const planned = new Map();
        for (const candidate of selected) {
            const key = this.scanKeys.get(candidate.id);
            if (!planned.has(key)) planned.set(key, candidate.message);
        }
        const keyStatus = (candidate) => {
            const key = this.scanKeys.get(candidate.id);
            if (!MESSAGE_KEY.test(key)) return { tone: 'bad', text: 'invalid key', ok: false };
            const existing = reference.get(key);
            if (existing !== undefined && existing !== null) return existing === candidate.message ? { tone: 'ok', text: 'reuses message', ok: true } : { tone: 'bad', text: `holds "${existing}"`, ok: false };
            const owner = functions.get(messageFunction(key));
            if (owner && owner !== key) return { tone: 'bad', text: `same function as ${owner}`, ok: false };
            if (planned.get(key) !== undefined && planned.get(key) !== candidate.message) return { tone: 'bad', text: 'used for another text', ok: false };
            return { tone: 'info', text: 'new message', ok: true };
        };
        const blocked = selected.filter((candidate) => !keyStatus(candidate).ok);
        const files = new Map();
        for (const candidate of candidates) {
            if (!files.has(candidate.file)) files.set(candidate.file, []);
            files.get(candidate.file).push(candidate);
        }
        const toolbar = h(
            'div',
            { class: 'tx-extract-bar' },
            h('span', { class: 'note', text: `${plural(scan.candidates.length, 'text')} in ${plural(scan.files, '.svelte file')}. ${selected.length} selected${candidates.length < scan.candidates.length ? `, ${candidates.length} shown` : ''}.` }),
            h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: this.showIgnored, onchange: (event) => ((this.showIgnored = event.target.checked), this.draw()) }), `Show ignored (${scan.candidates.filter((candidate) => this.ignored.has(candidate.ignoreId)).length})`),
            h('span', { class: 'tx-spacer' }),
            button('Select none', () => (this.scanSelected.clear(), this.draw()), { small: true, disabled: selected.length === 0 }),
            button('Scan again', async () => {
                this.scan = null;
                this.draw();
                await this.loadScan();
                this.draw();
            }, { small: true }),
            button(`Extract ${selected.length}`, () => this.extract(selected), { small: true, tone: 'primary', disabled: selected.length === 0 || blocked.length > 0, title: blocked.length ? 'Fix the keys marked in red first' : `Adds the messages to every language and replaces the texts with m. calls` })
        );
        if (scan.candidates.length === 0) return [toolbar, card('Hardcoded texts', {}, empty('No hardcoded texts found.', 'Every text in markup, in attributes such as placeholder, title, alt and aria-label, and in script strings goes through a message.'))];
        const cards = [...files.entries()].map(([file, items]) => {
            const fileAll = items.every((candidate) => this.scanSelected.has(candidate.id));
            return card(
                file,
                {
                    sub: plural(items.length, 'text'),
                    flush: true,
                    tools: [
                        h('label', { class: 'check' }, h('input', { type: 'checkbox', checked: fileAll, onchange: (event) => (items.forEach((candidate) => (event.target.checked && !this.ignored.has(candidate.ignoreId) ? this.scanSelected.add(candidate.id) : this.scanSelected.delete(candidate.id))), this.draw()) }), 'All in file'),
                        button('Open', () => openInEditor(items[0].path, items[0].line), { small: true, tone: 'ghost' })
                    ]
                },
                table(
                    [
                        {
                            label: '',
                            cell: (candidate) =>
                                h('input', {
                                    type: 'checkbox',
                                    'aria-label': `Extract ${candidate.message}`,
                                    disabled: this.ignored.has(candidate.ignoreId),
                                    checked: this.scanSelected.has(candidate.id),
                                    onchange: (event) => (event.target.checked ? this.scanSelected.add(candidate.id) : this.scanSelected.delete(candidate.id), this.draw())
                                })
                        },
                        { label: 'Line', num: true, cell: (candidate) => h('button', { type: 'button', class: 'link-button mono', title: 'Open in your editor', onclick: () => openInEditor(candidate.path, candidate.line) }, String(candidate.line)) },
                        { label: 'Text', cell: (candidate) => h('div', {}, h('div', { text: candidate.message }), candidate.attribute ? h('span', { class: 'faint', text: `${candidate.attribute} attribute` }) : candidate.script ? h('span', { class: 'faint', text: 'in the script' }) : null) },
                        {
                            label: 'Key',
                            cell: (candidate) => {
                                const status = keyStatus(candidate);
                                return h(
                                    'div',
                                    { class: 'tx-key-edit' },
                                    h('input', {
                                        class: 'input sm mono',
                                        value: this.scanKeys.get(candidate.id),
                                        'aria-label': `Key for ${candidate.message}`,
                                        spellcheck: 'false',
                                        onchange: (event) => {
                                            this.scanKeys.set(candidate.id, event.target.value.trim());
                                            this.draw();
                                        }
                                    }),
                                    pill(status.text, status.tone)
                                );
                            }
                        },
                        {
                            label: 'Becomes',
                            cell: (candidate) => {
                                const key = this.scanKeys.get(candidate.id);
                                const replacement = MESSAGE_KEY.test(key) ? candidate.replacement.replace(/m\.[A-Za-z_]\w*\(/, `m.${messageFunction(key)}(`) : candidate.replacement;
                                return h('div', { class: 'tx-change' }, h('code', { class: 'tx-before', text: candidate.original }), h('code', { text: replacement }));
                            }
                        },
                        {
                            label: '',
                            cell: (candidate) =>
                                this.ignored.has(candidate.ignoreId)
                                    ? button('Unignore', () => this.ignoreText(candidate, false), { small: true, tone: 'ghost' })
                                    : button('Ignore', () => this.ignoreText(candidate, true), { small: true, tone: 'ghost', title: 'Hide this text from the scan in this browser' })
                        }
                    ],
                    items,
                    (candidate) => (this.ignored.has(candidate.ignoreId) ? 'tx-ignored' : null)
                )
            );
        });
        return [toolbar, h('p', { class: 'note tx-explain', text: 'Texts between tags, in placeholder, title, alt, aria-label, label and similar attributes, and in script constants, arrays and objects. Addresses, paths, CSS classes and names such as url, icon or tags are left out. Expressions inside a text become parameters. Each extracted text is added to every language file, with the original text as a start, and the component imports m from #i18n.' }), ...(cards.length ? cards : [card('Hardcoded texts', {}, empty('No text matches the filter.'))])];
    },
    ignoreText(candidate, ignore) {
        if (ignore) {
            this.ignored.add(candidate.ignoreId);
            this.scanSelected.delete(candidate.id);
        } else {
            this.ignored.delete(candidate.ignoreId);
        }
        writeStoredSet(IGNORED_TEXTS_KEY, this.ignored);
        this.draw();
    },
    async extract(selected) {
        const items = selected.map((candidate) => ({ file: candidate.file, start: candidate.start, end: candidate.end, original: candidate.original, key: this.scanKeys.get(candidate.id) }));
        const result = await postJson(`${TRANSLATIONS}/extract`, { items });
        if (!result.ok) {
            toast(result.error);
            if (result.status === 409) await this.loadScan();
            this.draw();
            return;
        }
        toast(`Extracted ${plural(items.length, 'text')} in ${plural(result.data.files.length, 'file')}`);
        await this.loadScan();
        await this.refresh({ quiet: true });
    },
    async saveDrafts() {
        if (this.drafts.size === 0) return toast('Nothing to save');
        const changes = [...this.drafts.entries()].map(([id, value]) => {
            const [key, locale] = id.split('\u0000');
            return { key, locale, value };
        });
        const broken = changes.filter((change) => {
            const message = this.data.messages.find((item) => item.key === change.key);
            return message && this.cellState(message, change.locale).bad;
        });
        if (broken.length && !confirm(`${plural(broken.length, 'text')} has parameters that differ from ${this.data.default} or a broken plural. The build fails until they match. Save anyway?`)) return;
        if (this.saveButton) this.saveButton.disabled = true;
        const result = await postJson(`${TRANSLATIONS}/save`, { changes });
        if (this.saveButton) this.saveButton.disabled = false;
        if (!result.ok) return toast(result.error);
        for (const change of changes) {
            const message = this.data.messages.find((item) => item.key === change.key);
            if (message) message.values[change.locale] = change.value;
        }
        this.drafts.clear();
        toast(`Saved ${plural(changes.length, 'text')}. Vite and the app pick them up.`);
        this.draw();
        setTimeout(() => current === this && this.refresh({ quiet: true }), 1200);
    },
    updateBar() {
        if (!this.bar) return;
        const count = this.drafts.size;
        this.bar.hidden = count === 0;
        if (count === 0) return;
        this.saveButton = button('Save', () => this.saveDrafts(), { tone: 'primary', small: true, title: 'Save every change (Ctrl+S)' });
        this.bar.replaceChildren(
            h('span', {}, h('strong', { text: plural(count, 'unsaved change') }), h('span', { class: 'note', text: ' Ctrl+S saves, Esc in a field undoes it' })),
            h(
                'span',
                { class: 'tx-actions' },
                button('Discard', () => {
                    if (!confirm(`Discard ${plural(count, 'unsaved change')}?`)) return;
                    this.drafts.clear();
                    this.draw();
                }, { small: true }),
                this.saveButton
            )
        );
    },
    async rename(from, to) {
        if (!to || to === from) return;
        if (!MESSAGE_KEY.test(to)) return toast('Start with a letter, then letters, digits, - and _.');
        const result = await postJson(`${TRANSLATIONS}/rename`, { from, to });
        if (!result.ok) return toast(result.error);
        for (const locale of this.data.locales) {
            const id = this.draftId(from, locale);
            if (this.drafts.has(id)) {
                this.drafts.set(this.draftId(to, locale), this.drafts.get(id));
                this.drafts.delete(id);
            }
        }
        this.expanded.delete(from);
        this.expanded.add(to);
        toast(`Renamed to ${to}${result.data.files.length ? `, ${plural(result.data.files.length, 'file')} updated` : ''}`);
        await this.refresh({ quiet: true });
    },
    async remove(keys) {
        if (keys.length === 0) return;
        const names = keys.length > 6 ? `${keys.slice(0, 6).join(', ')} and ${keys.length - 6} more` : keys.join(', ');
        if (!confirm(`Delete ${plural(keys.length, 'message')} from every language file?\n\n${names}`)) return;
        const result = await postJson(`${TRANSLATIONS}/delete`, { keys });
        if (!result.ok) return toast(result.error);
        for (const key of keys) for (const locale of this.data.locales) this.drafts.delete(this.draftId(key, locale));
        this.selectedUnused = null;
        toast(`Deleted ${plural(result.data.deleted, 'message')}`);
        await this.refresh({ quiet: true });
    },
    async merge(into, keys) {
        const others = keys.filter((key) => key !== into);
        if (!confirm(`Keep ${into}, point the m. calls of ${others.join(', ')} at it, and delete ${others.length === 1 ? 'that key' : 'those keys'}?`)) return;
        const result = await postJson(`${TRANSLATIONS}/merge`, { into, keys });
        if (!result.ok) return toast(result.error);
        toast(`Merged into ${into}${result.data.files.length ? `, ${plural(result.data.files.length, 'file')} updated` : ''}`);
        await this.refresh({ quiet: true });
    }
});

defineSection({
    id: 'cookies',
    label: 'Cookies',
    group: 'Browser',
    intro: 'What this browser sends, and what the server reads from it. Declared cookies show their type and whether the value fits.',
    mount(container) {
        this.clearAll = button('Clear all', async () => {
            await post(`${BASE}/cookies/clear`);
            toast('Cookies cleared');
            void this.refresh();
        }, { tone: 'danger' });
        container.append(pageHead(this, this.clearAll, refreshButton(() => this.refresh())));
        this.body = body(container);
    },
    async refresh() {
        const result = await getJson(`${BASE}/cookies`);
        if (!this.body) return;
        if (!result.ok) {
            this.body.replaceChildren(empty('The cookie inspector is not available.', 'It needs the dev panel: dev { panel = true }.'));
            return;
        }
        const cookies = result.data.cookies;
        this.clearAll.disabled = !cookies.some((cookie) => cookie.sent);
        const note = h('p', { class: 'note', style: { margin: '0 0 12px' } }, 'Cookies with a narrower path, such as ', h('code', { text: 'Path=/api' }), ', are not sent to this page. The dev panel of the app shows those.');
        if (cookies.length === 0) {
            this.body.replaceChildren(note, card('Cookies', {}, empty('This browser sends no cookies.', 'Sign in or change a setting in the app, then refresh.')));
            return;
        }
        this.body.replaceChildren(
            note,
            card(
                'Cookies',
                { sub: `${cookies.filter((cookie) => cookie.sent).length} sent`, flush: true },
                table(
                    [
                        { label: 'Name', cell: (row) => h('div', {}, h('code', { text: row.name }), h('div', { class: 'chips', style: { marginTop: '4px' } }, row.declared ? pill('declared', 'accent') : null, row.session !== undefined ? pill('session', 'info') : null, row.sent ? null : pill('not sent'))) },
                        { label: 'Value', cell: (row) => (row.sent ? h('code', { title: row.value, text: row.value.length > 80 ? `${row.value.slice(0, 80)}...` : row.value }) : h('span', { class: 'faint', text: '-' })) },
                        {
                            label: 'Server reads',
                            cell: (row) => {
                                if (row.session !== undefined) return h('code', { text: row.session });
                                if (!row.declared) return h('span', { class: 'faint', text: 'not declared' });
                                return h(
                                    'div',
                                    {},
                                    row.declared.fits ? h('code', { text: row.declared.reads ?? 'nothing' }) : pill('does not fit the type', 'bad'),
                                    h('div', { class: 'faint', text: `${row.declared.type}, ${row.declared.options}` })
                                );
                            }
                        },
                        {
                            label: '',
                            cell: (row) =>
                                row.sent
                                    ? button('Clear', async () => {
                                          await post(`${BASE}/cookies/clear?name=${encodeURIComponent(row.name)}`);
                                          void this.refresh();
                                      }, { small: true })
                                    : ''
                        }
                    ],
                    cookies
                )
            )
        );
    },
    leave() {
        this.body = null;
    }
});

async function clearBrowserData() {
    const quietly = async (work) => {
        try {
            await work();
        } catch {
            return;
        }
    };
    await quietly(() => fetch(`${BASE}/clear-site-data`, { method: 'POST', headers: DEV_HEADER }));
    await quietly(() => localStorage.clear());
    await quietly(() => sessionStorage.clear());
    await quietly(async () => Promise.all((await caches.keys()).map((name) => caches.delete(name))));
    await quietly(async () => Promise.all((await navigator.serviceWorker.getRegistrations()).map((worker) => worker.unregister())));
    await quietly(async () =>
        Promise.all(
            (await indexedDB.databases()).map(
                (database) =>
                    new Promise((resolve) => {
                        const request = indexedDB.deleteDatabase(database.name);
                        request.onsuccess = request.onerror = request.onblocked = resolve;
                    })
            )
        )
    );
}

function diagnostics() {
    const status = state.status ?? {};
    const lines = ['ktor-svelte diagnostics', ''];
    for (const [name, version] of Object.entries(status.versions ?? {})) lines.push(`- ${name}: ${version}`);
    const app = status.app ?? {};
    if (app.version) lines.push(`- App: ${app.version}${app.commit ? ` (${app.commit})` : ''}`);
    lines.push(`- Health: ${status.health ?? 'unknown'}`);
    const dev = status.status?.dev;
    if (dev) lines.push(`- Dev proxy: ${dev.proxy ? `${dev.url}, ${dev.reachable ? 'reachable' : 'not answering'}` : 'off'}`);
    const build = status.status?.build;
    if (build) lines.push(`- Build: ${build.present ? `${build.files} files` : 'none'}`);
    lines.push(`- Browser: ${navigator.userAgent}`, '', 'Settings:');
    for (const line of status.settings ?? []) lines.push(`- ${line}`);
    return lines.join('\n');
}

defineSection({
    id: 'tools',
    label: 'Tools',
    group: 'Tools',
    intro: 'Reset state in this browser and on the server, and open other dev pages.',
    async refresh() {
        if (!state.config) await loadConfig();
        if (!this.docs) return;
        const settings = settingsOf();
        this.docs.replaceChildren(state.config?.developmentMode && settings.apiDocs ? h('a', { class: 'btn', href: settings.apiDocsPath, target: '_blank', rel: 'noopener', text: 'API docs' }) : null);
    },
    mount(container) {
        container.append(pageHead(this));
        this.docs = h('span', {});
        const action = (title, text, label, run, tone) =>
            card(
                title,
                {},
                h(
                    'div',
                    { class: 'tool' },
                    h('p', { text }),
                    button(label, async (event) => {
                        const target = event.currentTarget;
                        target.disabled = true;
                        try {
                            await run();
                        } finally {
                            target.disabled = false;
                        }
                    }, { tone })
                )
            );
        const links = card(
            'Pages',
            {},
            h(
                'div',
                { class: 'tool' },
                h('p', { text: 'Other pages the app serves while you develop.' }),
                h(
                    'div',
                    { class: 'chips' },
                    h('a', { class: 'btn', href: '/', target: '_blank', rel: 'noopener', text: 'The app' }),
                    h('a', { class: 'btn', href: '/_ktor-svelte/routes', target: '_blank', rel: 'noopener', text: 'Route table' }),
                    this.docs,
                    h('a', { class: 'btn', href: `${DOCS}/guide/dev-workflow#dev-dashboard`, target: '_blank', rel: 'noopener', text: 'Documentation' })
                )
            )
        );
        container.append(
            h(
                'div',
                { class: 'grid three' },
                action('Clear site data', 'Cookies, storage, caches and service workers of this app in this browser, so the next visit is a first visit. Open app tabs keep what they hold in memory until they reload.', 'Clear site data', async () => {
                    await clearBrowserData();
                    toast('Site data cleared');
                }, 'danger'),
                action('Collect garbage', 'Ask the JVM for a garbage collection, to see how much memory is really still in use.', 'Collect garbage', async () => {
                    await post(`${BASE}/runtime/gc`);
                    toast('Asked the JVM for a garbage collection');
                }),
                action('Clear caught emails', 'Forget every email the app sent in development.', 'Clear emails', async () => {
                    toast((await post(`${BASE}/emails/clear`)) ? 'Emails cleared' : 'Emails are not caught in this app');
                    state.emails = [];
                    updateBadges();
                }),
                action('Clear cookies', 'Remove the cookies this browser sends to the app, sessions included, through the server.', 'Clear cookies', async () => {
                    const response = await fetch(`${BASE}/cookies/clear`, { method: 'POST', headers: DEV_HEADER }).catch(() => null);
                    const cleared = response?.ok ? (await response.json()).cleared : 0;
                    toast(`${cleared} cookie${cleared === 1 ? '' : 's'} cleared`);
                }),
                action('Copy diagnostics', 'Versions, settings and the state of Vite as text, for a bug report or a question.', 'Copy diagnostics', async () => {
                    const status = await getJson(`${BASE}/status`);
                    if (status.ok) state.status = status.data;
                    await copyText(diagnostics());
                }),
                links,
                card('Keyboard', {}, kv([[h('span', { class: 'kbd', text: '/' }), 'Filter the list on this page'], [h('span', { class: 'kbd', text: 'r' }), 'Load again'], [h('span', {}, h('span', { class: 'kbd', text: '[' }), ' ', h('span', { class: 'kbd', text: ']' })), 'Previous and next section'], [h('span', {}, h('span', { class: 'kbd', text: 'Up' }), ' ', h('span', { class: 'kbd', text: 'Down' })), 'Move through requests'], [h('span', { class: 'kbd', text: 'Ctrl+S' }), 'Save translations']]))
            )
        );
    }
});

function route() {
    show(location.hash.slice(1).split('?')[0] || 'overview');
}

document.addEventListener('keydown', (event) => {
    const typing = event.target instanceof HTMLElement && (event.target.matches('input, select, textarea') || event.target.isContentEditable);
    if (typing || event.metaKey || event.ctrlKey || event.altKey) return;
    if (event.key === '/') {
        const filter = document.querySelector('[data-filter], [data-icon-filter]');
        if (filter) {
            event.preventDefault();
            filter.focus();
        }
    } else if (event.key === 'r') {
        void current?.refresh?.();
    } else if (event.key === '[' || event.key === ']') {
        const at = sections.indexOf(current);
        const next = sections[(at + (event.key === ']' ? 1 : -1) + sections.length) % sections.length];
        location.hash = next.id;
    }
});

document.addEventListener('visibilitychange', () => {
    if (document.hidden) {
        stopTimer();
        stopStreams();
        state.connected = false;
        state.restarted = false;
    } else {
        startStreams();
        void current?.refresh?.({ quiet: true });
        startTimer();
    }
    setLive();
});

window.addEventListener('hashchange', route);

setUpTheme();
renderNav();
setLive();
startStreams();
route();
void getJson(`${BASE}/status`).then((result) => {
    if (result.ok) state.status = result.data;
    renderTop();
});
void getJson(`${BASE}/migrations`).then((result) => {
    if (result.ok) state.migrations = result.data;
    updateBadges();
});
void getJson(TRANSLATIONS).then((result) => {
    if (result.ok) state.translations = result.data;
    updateBadges();
});
void loadConfig().then(async () => {
    await loadEmails();
    updateBadges();
});
