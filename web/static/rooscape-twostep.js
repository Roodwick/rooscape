// Rooscape: two-factor on the Account page (web/rooscape_twostep.py adds the section and the sign-in's code box; the
// world answers totp_status, totp_begin, totp_confirm and totp_off: server platform.accounts.RooscapeTwoStep).
// The key and the recovery codes are each shown once and kept nowhere on the page after.
(() => {
    const q = s => document.querySelector(s);
    const WHY = { login: 'That password is not right.', session: 'Your sign-in has ended: reload the page and sign in again.', limit: 'Too many attempts: wait ten minutes.',
        code: 'Enter the code from your authenticator app.', code_wrong: 'That code is not right. Codes change every 30 seconds and each works once: try the next one.',
        unavailable: 'The world is not answering. Try again in a minute.', closed: 'Accounts are closed on this site right now.' };
    const why = d => d.why || WHY[d.error] || 'That did not work.';

    // ---- the sign-in: an answer that asks for the code shows its box (site.js calls this for a refused sign-in) ----
    window.rooscapeTwoStep = {
        login(d, form) {
            if (d.error !== 'code' && d.error !== 'code_wrong') return false;
            const row = q('#login-code-row'), m = q('#login-msg');
            row.hidden = false;
            m.className = 'msg ' + (d.error === 'code_wrong' ? 'bad' : '');
            m.textContent = why(d);
            form.code.value = '';
            form.code.focus();
            return true;
        },
        qr, // for its test
    };

    // ---- a QR code of [text] (bytes, error correction L, versions 1 to 9, mask 0): rows of booleans ----
    function qr(text) {
        const bytes = Array.from(new TextEncoder().encode(text));
        // version: [codewords in all, error-correction codewords a block, blocks, alignment centres]
        const V = [null, [26, 7, 1, []], [44, 10, 1, [6, 18]], [70, 15, 1, [6, 22]], [100, 20, 1, [6, 26]], [134, 26, 1, [6, 30]],
            [172, 18, 2, [6, 34]], [196, 20, 2, [6, 22, 38]], [242, 24, 2, [6, 24, 42]], [292, 30, 2, [6, 26, 46]]];
        let v = 1;
        while (v < 10 && V[v][0] - V[v][1] * V[v][2] < bytes.length + 2) v++;
        if (v === 10) return null;
        const [total, ecLen, blocks, align] = V[v], dataLen = total - ecLen * blocks, n = 17 + 4 * v;
        // the data: byte mode, its length, the bytes, a terminator, then padding
        const bits = [];
        const put = (value, len) => { for (let i = len - 1; i >= 0; i--) bits.push((value >> i) & 1); };
        put(4, 4); put(bytes.length, 8); bytes.forEach(b => put(b, 8)); put(0, Math.min(4, dataLen * 8 - bits.length));
        while (bits.length % 8) bits.push(0);
        const data = [];
        for (let i = 0; i < bits.length; i += 8) data.push(parseInt(bits.slice(i, i + 8).join(''), 2));
        for (let pad = 0xec; data.length < dataLen; pad ^= 0xec ^ 0x11) data.push(pad);
        // Reed-Solomon over GF(256), polynomial 0x11d
        const exp = [], log = [];
        for (let i = 0, x = 1; i < 255; i++) { exp[i] = x; log[x] = i; x <<= 1; if (x & 256) x ^= 0x11d; }
        const mul = (a, b) => a && b ? exp[(log[a] + log[b]) % 255] : 0;
        let gen = [1];
        for (let i = 0; i < ecLen; i++) { const next = gen.concat(0); for (let j = 0; j < gen.length; j++) next[j + 1] ^= mul(gen[j], exp[i]); gen = next; }
        const per = dataLen / blocks, parts = [], ecs = [];
        for (let b = 0; b < blocks; b++) {
            const part = data.slice(b * per, (b + 1) * per), rem = new Array(ecLen).fill(0);
            for (const d of part) { const f = d ^ rem.shift(); rem.push(0); for (let j = 0; j < ecLen; j++) rem[j] ^= mul(gen[j + 1], f); }
            parts.push(part); ecs.push(rem);
        }
        const words = [];
        for (let i = 0; i < per; i++) parts.forEach(p => words.push(p[i]));
        for (let i = 0; i < ecLen; i++) ecs.forEach(e => words.push(e[i]));
        // the fixed patterns
        const m = Array.from({ length: n }, () => new Array(n).fill(false)), fixed = Array.from({ length: n }, () => new Array(n).fill(false));
        const set = (r, c, on) => { if (r >= 0 && r < n && c >= 0 && c < n) { m[r][c] = on; fixed[r][c] = true; } };
        for (const [r0, c0] of [[0, 0], [0, n - 7], [n - 7, 0]])
            for (let r = -1; r <= 7; r++) for (let c = -1; c <= 7; c++)
                set(r0 + r, c0 + c, r >= 0 && r <= 6 && c >= 0 && c <= 6 && (r === 0 || r === 6 || c === 0 || c === 6 || (r >= 2 && r <= 4 && c >= 2 && c <= 4)));
        for (const r0 of align) for (const c0 of align) {
            if (fixed[r0][c0]) continue;
            for (let r = -2; r <= 2; r++) for (let c = -2; c <= 2; c++) set(r0 + r, c0 + c, Math.max(Math.abs(r), Math.abs(c)) !== 1);
        }
        for (let i = 8; i < n - 8; i++) { if (!fixed[6][i]) set(6, i, i % 2 === 0); if (!fixed[i][6]) set(i, 6, i % 2 === 0); }
        set(n - 8, 8, true);
        // the format (error correction L, mask 0) and, from version 7, the version, each with its BCH check bits
        const bch = (value, len, poly, polyLen) => { let x = value << (polyLen - 1); for (let i = len + polyLen - 2; i >= polyLen - 1; i--) if ((x >> i) & 1) x ^= poly << (i - polyLen + 1); return (value << (polyLen - 1)) | x; };
        const format = bch(0b01000, 5, 0x537, 11) ^ 0x5412;
        for (let i = 0; i < 15; i++) {
            const on = ((format >> i) & 1) === 1;
            if (i < 6) set(i, 8, on); else if (i < 8) set(i + 1, 8, on); else set(n - 15 + i, 8, on);
            if (i < 8) set(8, n - 1 - i, on); else if (i < 9) set(8, 7, on); else set(8, 14 - i, on);
        }
        if (v >= 7) {
            const info = bch(v, 6, 0x1f25, 13);
            for (let i = 0; i < 18; i++) { const on = ((info >> i) & 1) === 1; set(Math.floor(i / 3), n - 11 + i % 3, on); set(n - 11 + i % 3, Math.floor(i / 3), on); }
        }
        // the codewords, two columns at a time from the bottom right, up then down; mask 0 turns (row + column) even
        let at = 0, up = true;
        for (let c = n - 1; c > 0; c -= 2) {
            if (c === 6) c--;
            for (let k = 0; k < n; k++) {
                const r = up ? n - 1 - k : k;
                for (const cc of [c, c - 1]) {
                    if (fixed[r][cc]) continue;
                    const bit = at < words.length * 8 ? (words[at >> 3] >> (7 - (at & 7))) & 1 : 0;
                    at++;
                    m[r][cc] = (bit === 1) !== ((r + cc) % 2 === 0);
                }
            }
            up = !up;
        }
        return m;
    }

    function drawQr(box, text) {
        box.textContent = '';
        const m = qr(text);
        if (!m) return;
        const NS = 'http://www.w3.org/2000/svg', n = m.length, svg = document.createElementNS(NS, 'svg');
        svg.setAttribute('viewBox', `0 0 ${n + 8} ${n + 8}`); svg.setAttribute('width', '220'); svg.setAttribute('height', '220');
        svg.setAttribute('role', 'img'); svg.setAttribute('aria-label', 'QR code for your authenticator app'); svg.setAttribute('shape-rendering', 'crispEdges');
        const back = document.createElementNS(NS, 'rect');
        back.setAttribute('width', n + 8); back.setAttribute('height', n + 8); back.setAttribute('fill', '#fff');
        const path = document.createElementNS(NS, 'path');
        let d = '';
        m.forEach((row, r) => row.forEach((on, c) => { if (on) d += `M${c + 4} ${r + 4}h1v1h-1z`; }));
        path.setAttribute('d', d); path.setAttribute('fill', '#000');
        svg.append(back, path);
        box.append(svg);
    }

    // ---- the section ----
    const name = document.body.dataset.account;
    if (!q('#sec-twostep') || !name) return;
    const say = (text, cls) => { const m = q('#ts-msg'); m.textContent = text || ''; m.className = 'msg ' + (cls || ''); };
    async function act(action, body) {
        const r = await fetch('/api/account/' + action, { method: 'POST', headers: { 'Content-Type': 'application/json' }, body: JSON.stringify({ name, ...body }) }).catch(() => null);
        return r ? await r.json().catch(() => ({ error: 'failed' })) : { error: 'unavailable' };
    }
    async function busy(form, work) {
        const b = form.querySelector('button[type=submit]');
        b.disabled = true;
        try { return await work(); } finally { b.disabled = false; }
    }
    function show(d) {
        q('#ts-sum').textContent = d.on ? 'On' : 'Off';
        q('#ts-state').textContent = d.on ? `Two-factor is on: ${d.recovery} recovery codes left.`
            : 'Two-factor is off.' + (d.required ? ' This login is staff: turn it on to log in to the game.' : '');
        q('#ts-begin').hidden = d.on || !q('#ts-setup').hidden;
        q('#ts-off-box').hidden = !d.on || d.required;
    }
    const begin = q('#ts-begin'), confirm = q('#ts-confirm'), off = q('#ts-off');
    begin.addEventListener('submit', async e => {
        e.preventDefault();
        say('');
        const d = await busy(begin, () => act('totp_begin', { password: begin.password.value }));
        if (!d.ok) return say(why(d), 'bad');
        begin.reset();
        q('#ts-secret').textContent = d.secret.replace(/(.{4})/g, '$1 ').trim();
        q('#ts-uri').href = d.uri;
        drawQr(q('#ts-qr'), d.uri);
        q('#ts-setup').hidden = false; begin.hidden = true;
        confirm.code.focus();
    });
    confirm.addEventListener('submit', async e => {
        e.preventDefault();
        say('');
        const d = await busy(confirm, () => act('totp_confirm', { code: confirm.code.value.trim() }));
        if (!d.ok) { say(why(d), 'bad'); return confirm.code.select(); }
        q('#ts-setup').hidden = true; q('#ts-secret').textContent = ''; q('#ts-qr').textContent = ''; q('#ts-uri').removeAttribute('href'); confirm.reset();
        q('#ts-codes').textContent = d.codes.join('\n');
        q('#ts-recovery').hidden = false;
        show(d);
        q('#ts-recovery h2').focus();
    });
    off.addEventListener('submit', async e => {
        e.preventDefault();
        say('');
        const d = await busy(off, () => act('totp_off', { password: off.password.value, code: off.code.value.trim() }));
        if (!d.ok) return say(why(d), 'bad');
        off.reset(); q('#ts-recovery').hidden = true; q('#ts-codes').textContent = '';
        show(d);
        say('Two-factor is off.', 'good');
    });
    (async () => { const d = await act('totp_status', {}); if (d.ok) show(d); else if (d.error !== 'session') say(why(d), 'bad'); })();
})();
