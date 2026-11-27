/* global Core */
(function () {
  const C = Core, MIN = C.MIN;
  const DAY_SHORT = ['L', 'M', 'M', 'J', 'V', 'S', 'D'];
  const DAY_NAMES = ['Lundi', 'Mardi', 'Mercredi', 'Jeudi', 'Vendredi', 'Samedi', 'Dimanche'];
  const $ = s => document.querySelector(s);
  const esc = s => String(s ?? '').replace(/[&<>"']/g, c => ({ '&': '&amp;', '<': '&lt;', '>': '&gt;', '"': '&quot;', "'": '&#39;' }[c]));
  const fmtClock = ms => { const t = Math.ceil(Math.max(0, ms) / 1000); return String(Math.floor(t / 60)).padStart(2, '0') + ':' + String(t % 60).padStart(2, '0'); };

  // ---------------------------------------------------------------------------- Stockage local
  const KEY = 'pomodoro:v1';
  const DEFAULT = { sessions: [], settings: { work: 25, brk: 5, strict: false, keepAwake: false }, manual: null, skipped: [], synced: '' };
  let S;
  try { S = Object.assign(structuredClone(DEFAULT), JSON.parse(localStorage.getItem(KEY) || '{}')); }
  catch (e) { S = structuredClone(DEFAULT); }
  S.settings = Object.assign({}, DEFAULT.settings, S.settings);
  const save = () => { try { localStorage.setItem(KEY, JSON.stringify(S)); } catch (e) { /* stockage indisponible */ } };
  const uid = () => Math.random().toString(36).slice(2, 10);

  // ---------------------------------------------------------------------------- État courant
  function currentRun(now) {
    if (S.manual && C.snapshot(S.manual, now)) return S.manual;
    if (S.manual && now >= S.manual.startAt + S.manual.cycles * (S.manual.workMs + S.manual.breakMs)) { S.manual = null; save(); }
    return C.ongoing(S.sessions, now, S.settings, S.skipped);
  }
  const currentSnap = now => C.snapshot(currentRun(now), now);
  const canStop = snap => !(S.settings.strict && snap && snap.phase === 'work');

  // Raccourci iOS : contenu à coller, et empreinte pour savoir s'il est à jour.
  const locale = navigator.language || 'fr-FR';
  const shortcutTokens = () => C.blockedTokens(S.sessions, S.settings, locale);
  const gateUrl = () => location.origin + location.pathname.replace(/index\.html$/, '') + '#gate=' + C.encodePlan(S.sessions, S.settings);
  const syncHash = () => { const t = shortcutTokens() + '|' + gateUrl(); let h = 0; for (let i = 0; i < t.length; i++) h = (h * 31 + t.charCodeAt(i)) | 0; return String(h); };
  const outOfSync = () => S.sessions.some(s => s.enabled) && S.synced !== syncHash();

  // ---------------------------------------------------------------------------- Alertes
  let audio;
  function beep(times) {
    try {
      audio = audio || new (window.AudioContext || window.webkitAudioContext)();
      for (let i = 0; i < times; i++) {
        const o = audio.createOscillator(), g = audio.createGain(), t = audio.currentTime + i * .35;
        o.frequency.value = 880; o.connect(g); g.connect(audio.destination);
        g.gain.setValueAtTime(.0001, t); g.gain.exponentialRampToValueAtTime(.3, t + .02); g.gain.exponentialRampToValueAtTime(.0001, t + .28);
        o.start(t); o.stop(t + .3);
      }
    } catch (e) { /* pas de son */ }
  }
  document.addEventListener('pointerdown', () => { try { audio = audio || new (window.AudioContext || window.webkitAudioContext)(); audio.resume(); } catch (e) {} }, { once: true });

  async function notify(title, body) {
    if (!('Notification' in window) || Notification.permission !== 'granted') return;
    try {
      const reg = await navigator.serviceWorker?.getRegistration();
      if (reg) reg.showNotification(title, { body, icon: 'icons/icon-192.png', tag: 'phase' });
      else new Notification(title, { body });
    } catch (e) {}
  }

  let lastPhaseKey = null;
  function watchTransitions(snap) {
    const k = snap ? snap.key + ':' + snap.index + ':' + snap.phase : 'idle';
    if (lastPhaseKey !== null && k !== lastPhaseKey) {
      if (!snap) { beep(3); notify('Session terminée 🎉', 'Bravo, tous les pomodoros sont faits.'); }
      else if (snap.phase === 'work') { beep(2); notify('🍅 Au travail — ' + (snap.index + 1) + '/' + snap.total, snap.task || snap.title); }
      else { beep(1); notify('☕ Pause ' + S.settings.brk + ' min', snap.nextTask ? 'Ensuite : ' + snap.nextTask : 'Tout est débloqué.'); }
    }
    lastPhaseKey = k;
  }

  let wakeLock = null;
  async function syncWakeLock(snap) {
    const want = S.settings.keepAwake && snap && document.visibilityState === 'visible';
    try {
      if (want && !wakeLock && navigator.wakeLock) { wakeLock = await navigator.wakeLock.request('screen'); wakeLock.addEventListener('release', () => { wakeLock = null; }); }
      if (!want && wakeLock) { await wakeLock.release(); wakeLock = null; }
    } catch (e) { wakeLock = null; }
  }

  function toast(msg) {
    const t = $('#toast'); t.textContent = msg; t.hidden = false;
    clearTimeout(toast.t); toast.t = setTimeout(() => { t.hidden = true; }, 2600);
  }
  async function copy(text, msg) {
    try { await navigator.clipboard.writeText(text); toast(msg); }
    catch (e) {
      const ta = document.createElement('textarea'); ta.value = text; document.body.appendChild(ta); ta.select();
      try { document.execCommand('copy'); toast(msg); } catch (e2) { toast('Copie impossible : sélectionne le texte à la main.'); }
      ta.remove();
    }
  }

  // ---------------------------------------------------------------------------- Rendu
  let tab = 'timer';
  try { tab = localStorage.getItem(KEY + ':tab') || 'timer'; } catch (e) {}

  function render() {
    document.querySelectorAll('#tabs button').forEach(b => b.classList.toggle('on', b.dataset.tab === tab));
    const v = $('#view');
    v.innerHTML = ({ timer: viewTimer, plan: viewPlan, block: viewBlock, settings: viewSettings })[tab]();
  }

  const stepper = (name, val, min, max) =>
    `<div class="stepper" data-stepper="${name}" data-min="${min}" data-max="${max}">
      <button type="button" data-step="-1" aria-label="Moins" ${val <= min ? 'disabled' : ''}>−</button><b>${val}</b>
      <button type="button" data-step="1" aria-label="Plus" ${val >= max ? 'disabled' : ''}>+</button></div>`;

  // --- Minuteur
  let manualCycles = 4, manualGoal = '';
  function viewTimer() {
    const now = Date.now(), snap = currentSnap(now);
    let h = `<h1>Pomodoro</h1>`;
    if (outOfSync()) h += `<div class="card warn clickable" data-go="block"><b>⚠️ Raccourci de blocage pas à jour.</b>
      <p class="muted">Ton planning a changé : recopie le texte dans le raccourci iPhone (onglet Blocage).</p></div>`;
    if (snap) return h + timerActive(snap, now);

    const next = C.nextStart(S.sessions, now, S.settings);
    h += `<div class="card"><div class="label">Prochaine session automatique</div>`;
    if (!next) h += `<p class="big">Rien de planifié.</p><button class="btn-link" data-go="plan">Remplir mon emploi du temps →</button>`;
    else {
      const d = new Date(next.startAt), t = new Date(); t.setHours(0, 0, 0, 0);
      const diff = Math.round((new Date(d).setHours(0, 0, 0, 0) - t) / 864e5);
      const day = diff === 0 ? "Aujourd'hui" : diff === 1 ? 'Demain' : DAY_NAMES[C.isoDay(d) - 1];
      const first = (next.session.tasks || []).find(x => x && x.trim());
      h += `<p class="big">${day} à ${C.fmtMin(next.session.start)}</p>
        <p>${esc(next.session.title || 'Session')} · ${next.session.cycles} pomodoros</p>
        <p class="muted">Démarre dans ${fmtDur(next.startAt - now)}${first ? ' · Première tâche : ' + esc(first) : ''}</p>`;
    }
    h += `</div>`;

    const endAt = new Date(now + manualCycles * (S.settings.work + S.settings.brk) * MIN);
    h += `<div class="card"><h2 style="margin-top:0">Lancer une session maintenant</h2>
      <label class="field"><span>Sur quoi tu bosses ?</span><input type="text" id="goal" value="${esc(manualGoal)}" placeholder="Ex. Chapitre 3 de maths"></label>
      <div class="row"><div class="grow">Pomodoros</div>${stepper('manual', manualCycles, 1, 12)}</div>
      <p class="muted">Fin à ${String(endAt.getHours()).padStart(2, '0')}:${String(endAt.getMinutes()).padStart(2, '0')} · ${S.settings.work} min travail / ${S.settings.brk} min pause</p>
      <button class="btn-primary" data-act="start">▶ Démarrer</button>
      <p class="muted">Le blocage par le raccourci iPhone ne couvre que les sessions de l'emploi du temps.</p></div>`;

    const today = C.isoDay(new Date());
    const list = S.sessions.filter(s => s.enabled && s.days.includes(today)).sort((a, b) => a.start - b.start);
    h += `<h2>Aujourd'hui</h2>` + (list.length ? `<div class="card">${list.map(itemHtml).join('')}</div>` : `<p class="muted">Aucune session prévue aujourd'hui.</p>`);
    return h;
  }

  function timerActive(snap, now) {
    const work = snap.phase === 'work', color = work ? 'var(--primary)' : 'var(--green)';
    const R = 120, L = 2 * Math.PI * R, prog = (now - snap.phaseStart) / (snap.phaseEnd - snap.phaseStart);
    const dots = Array.from({ length: snap.total }, (_, i) => `<i class="${i < snap.index ? 'done' : i === snap.index ? 'now' : ''}"></i>`).join('');
    const ok = canStop(snap);
    return `${snap.title ? `<p class="center-text big" style="margin-top:8px">${esc(snap.title)}</p>` : ''}
      <div class="dial"><svg viewBox="0 0 280 280"><circle class="track" cx="140" cy="140" r="${R}" fill="none" stroke-width="18"/>
        <circle class="bar" id="bar" cx="140" cy="140" r="${R}" fill="none" stroke="${color}" stroke-width="18" stroke-linecap="round"
          stroke-dasharray="${L}" stroke-dashoffset="${L * Math.min(1, Math.max(0, prog))}"/></svg>
        <div class="center"><div class="phase" style="color:${color}">${work ? 'TRAVAIL' : 'PAUSE'}</div>
          <div class="time" id="clock">${fmtClock(snap.phaseEnd - now)}</div>
          <div class="muted">Pomodoro ${snap.index + 1} / ${snap.total}</div></div></div>
      <div class="dots">${dots}</div>
      <div class="card">${work
        ? `<div class="label">🔒 Applis bloquées · Maintenant</div><p class="big">${esc(snap.task || "Pas de tâche prévue — concentre-toi sur l'essentiel.")}</p>`
        : `<div class="label">🔓 Pause · Respire, bouge, bois de l'eau</div>`}
        <div class="label" style="margin-top:12px">Ensuite</div>
        <p>${esc(snap.nextTask || (snap.index + 1 >= snap.total ? (work ? 'Pause puis fin de la session 🎉' : 'Fin de la session 🎉') : '—'))}</p></div>
      <button class="btn-ghost" style="width:100%" data-act="stop" ${ok ? '' : 'disabled'}>${ok ? '■ Arrêter la session' : '🔒 Mode strict : arrêt possible pendant la pause'}</button>`;
  }

  function itemHtml(s) {
    const end = s.start + s.cycles * (S.settings.work + S.settings.brk);
    const tasks = (s.tasks || []).slice(0, s.cycles).filter(t => t && t.trim());
    return `<div class="list-item clickable" data-edit="${s.id}">
      <div class="time">${C.fmtMin(s.start)}<br><span class="muted">${C.fmtMin(end)}</span></div>
      <div class="grow"><div class="title">${esc(s.title || 'Session')} · ${s.cycles} 🍅${s.enabled ? '' : ' <span class="muted">(désactivée)</span>'}</div>
      <div class="muted">${tasks.length ? tasks.map(esc).join(' → ') : 'Pas de tâches renseignées'}</div></div></div>`;
  }

  function fmtDur(ms) {
    const m = Math.max(0, Math.floor(ms / MIN)), d = Math.floor(m / 1440), h = Math.floor((m % 1440) / 60), mm = m % 60;
    return d ? `${d} j ${h} h` : h ? `${h} h ${mm} min` : `${mm + 1} min`;
  }

  // --- Planning
  function viewPlan() {
    let h = `<h1>Emploi du temps</h1><p class="muted">Les sessions démarrent toutes seules à l'heure prévue. Note à l'avance ce que tu feras à chaque pomodoro.</p>`;
    if (!S.sessions.length) h += `<div class="card soft"><p>Aucune session pour l'instant.</p><p class="muted">Appuie sur « + Session » pour créer ta première, par exemple du lundi au vendredi à 9:00, 4 pomodoros.</p></div>`;
    for (let d = 1; d <= 7; d++) {
      const list = S.sessions.filter(s => s.days.includes(d)).sort((a, b) => a.start - b.start);
      if (!list.length) continue;
      h += `<div class="day-title">${DAY_NAMES[d - 1]}</div><div class="card" style="margin-top:6px">${list.map(itemHtml).join('')}</div>`;
    }
    return h + `<div style="height:70px"></div><button class="fab" data-act="new">+ Session</button>`;
  }

  let draft = null;
  function openEditor(s) {
    draft = JSON.parse(JSON.stringify(s));
    while (draft.tasks.length < 12) draft.tasks.push('');
    renderEditor(); $('#sheet').hidden = false; document.body.style.overflow = 'hidden';
  }
  function closeEditor() { draft = null; $('#sheet').hidden = true; document.body.style.overflow = ''; render(); }
  function renderEditor() {
    const isNew = !S.sessions.some(x => x.id === draft.id), st = S.settings, cyc = st.work + st.brk;
    const tasks = Array.from({ length: draft.cycles }, (_, i) => {
      const from = draft.start + i * cyc;
      return `<label class="field"><span>🍅 ${i + 1} · ${C.fmtMin(from)}–${C.fmtMin(from + st.work)}</span>
        <input type="text" data-task="${i}" value="${esc(draft.tasks[i])}" placeholder="Ce que tu feras"></label>`;
    }).join('');
    $('#sheet').innerHTML = `<div class="inner">
      <div class="row"><button class="btn-link" data-act="cancel">Annuler</button><div class="grow center-text"><b>${isNew ? 'Nouvelle session' : 'Modifier'}</b></div>
        ${isNew ? '<span style="width:60px"></span>' : '<button class="btn-danger" data-act="delete">Supprimer</button>'}</div>
      <label class="field"><span>Nom</span><input type="text" id="d-title" value="${esc(draft.title)}" placeholder="Ex. Révisions, Projet…"></label>
      <div class="field"><span>Jours</span><div class="chips">${DAY_SHORT.map((l, i) => `<button type="button" class="chip ${draft.days.includes(i + 1) ? 'on' : ''}" data-day="${i + 1}" aria-label="${DAY_NAMES[i]}">${l}</button>`).join('')}</div></div>
      <div class="row field"><div class="grow">Début</div><input type="time" id="d-start" value="${C.fmtMin(draft.start)}" style="width:130px"></div>
      <div class="row"><div class="grow">Pomodoros</div>${stepper('draft', draft.cycles, 1, 12)}</div>
      <p class="muted">Fin à ${C.fmtMin(draft.start + draft.cycles * cyc)} (${draft.cycles * cyc} min)</p>
      <div class="row field"><div class="grow">Session active</div><label class="switch"><input type="checkbox" id="d-enabled" ${draft.enabled ? 'checked' : ''}><i></i></label></div>
      <h2>Programme de la session</h2><p class="muted">Ce que tu feras pendant chaque pomodoro. C'est affiché sur le minuteur et sur l'écran de blocage.</p>
      ${tasks}
      <div style="height:12px"></div>
      <button class="btn-primary" data-act="save" ${draft.days.length ? '' : 'disabled'}>Enregistrer</button>
      ${draft.days.length ? '' : '<p class="muted" style="color:var(--danger)">Choisis au moins un jour.</p>'}</div>`;
  }

  // --- Blocage
  function viewBlock() {
    const has = S.sessions.some(s => s.enabled);
    const tokens = shortcutTokens(), url = gateUrl();
    return `<h1>Blocage des applis</h1>
      <p class="muted">Un site web ne peut pas bloquer d'autres applis sur iPhone. On passe donc par l'appli <b>Raccourcis</b> d'Apple :
      quand tu ouvres Instagram (ou autre) pendant un pomodoro, elle te renvoie sur l'écran de blocage. Pendant la pause, rien ne se passe.</p>
      ${S.synced && !outOfSync() ? '<div class="card soft">✅ Ton raccourci est à jour avec ton planning.</div>' : ''}
      ${outOfSync() ? '<div class="card warn"><b>⚠️ À refaire :</b> ton planning a changé depuis la dernière copie. Recopie les 2 textes (étapes 3 et 4).</div>' : ''}
      ${has ? '' : '<div class="card warn">Crée d\'abord au moins une session dans le Planning.</div>'}
      <h2>1 · Créer le raccourci (une seule fois)</h2>
      <ol class="steps">
        <li>Ouvre l'appli <b>Raccourcis</b> → onglet <b>Raccourcis</b> → <b>+</b>. Nomme-le <code>Pomodoro Blocage</code>.</li>
        <li>Ajoute l'action <b>Texte</b>.</li>
        <li><button class="btn-ghost" data-act="copy-tokens" ${has ? '' : 'disabled'}>📋 Copier la liste des minutes bloquées</button><br>
          puis colle-la dans cette action <b>Texte</b>.</li>
        <li>Ajoute l'action <b>Date actuelle</b>, puis <b>Formater la date</b> : Format de date <b>Personnalisé</b>, chaîne de format <code>EEEEHHmm</code>.</li>
        <li>Ajoute <b>Si</b> : <i>Texte</i> <b>contient</b> <i>Date formatée</i>.</li>
        <li>Dans le « Si », ajoute <b>Ouvrir les URL</b> et colle :<br>
          <button class="btn-ghost" data-act="copy-url" ${has ? '' : 'disabled'}>📋 Copier le lien de l'écran de blocage</button></li>
        <li>Laisse le « Sinon » vide. Fini !</li>
      </ol>
      <h2>2 · L'automatisation</h2>
      <ol class="steps">
        <li>Raccourcis → onglet <b>Automatisation</b> → <b>+</b> → <b>App</b>.</li>
        <li>Choisis les applis à bloquer (Instagram, TikTok, YouTube…), coche <b>Est ouverte</b>, et sélectionne <b>Exécuter immédiatement</b>.</li>
        <li>Choisis le raccourci <code>Pomodoro Blocage</code>.</li>
      </ol>
      <p class="muted">Test : planifie une session qui démarre dans 2 minutes, recopie les textes, puis ouvre une appli bloquée pendant le travail.</p>
      <button class="btn-primary" data-act="mark-synced" ${has ? '' : 'disabled'}>J'ai collé les deux textes à jour</button>
      <h2>Aperçu</h2>
      <p class="muted">${tokens ? tokens.split(' ').length + ' minutes bloquées par semaine.' : '—'} <a href="${esc(url)}" target="_blank" rel="noopener">Voir l'écran de blocage</a></p>
      <h2>Rappels sonores</h2>
      <p class="muted">Un site ne peut pas sonner en arrière-plan sur iPhone. Pour être prévenu à chaque début de travail et de pause, même appli fermée, ajoute ton planning au <b>Calendrier</b> (avec une alerte à chaque créneau).</p>
      <button class="btn-ghost" style="width:100%" data-act="ics" ${has ? '' : 'disabled'}>📅 Ajouter au Calendrier (.ics)</button>
      <p class="muted">Si tu modifies ton planning, supprime l'ancien calendrier « Pomodoro » avant de réimporter.</p>`;
  }

  // --- Réglages
  function viewSettings() {
    const st = S.settings, n = 'Notification' in window ? Notification.permission : 'unsupported';
    const standalone = matchMedia('(display-mode: standalone)').matches || navigator.standalone;
    return `<h1>Réglages</h1>
      ${standalone ? '' : `<div class="card warn"><b>Installe l'appli sur ton écran d'accueil</b>
        <p class="muted">Dans Safari : bouton Partager <b>⬆︎</b> → <b>Sur l'écran d'accueil</b>. Elle s'ouvrira en plein écran, marchera hors-ligne et pourra t'envoyer des notifications.</p></div>`}
      <h2>Durées</h2>
      <div class="card">
        <div class="row"><div class="grow">Travail (min)</div>${stepper('work', st.work, 5, 90)}</div>
        <div class="row" style="margin-top:8px"><div class="grow">Pause (min)</div>${stepper('brk', st.brk, 1, 30)}</div>
        ${st.work !== 25 || st.brk !== 5 ? '<button class="btn-link" data-act="classic">Revenir au classique 25 / 5</button>' : ''}
      </div>
      <h2>Pendant une session</h2>
      <div class="card">
        <div class="row"><div class="grow"><b>Mode strict</b><div class="muted">Impossible d'arrêter la session pendant le travail.</div></div>
          <label class="switch"><input type="checkbox" data-setting="strict" ${st.strict ? 'checked' : ''}><i></i></label></div>
        <div class="row" style="margin-top:14px"><div class="grow"><b>Garder l'écran allumé</b><div class="muted">Pratique si le téléphone est posé à côté de toi.</div></div>
          <label class="switch"><input type="checkbox" data-setting="keepAwake" ${st.keepAwake ? 'checked' : ''}><i></i></label></div>
        <div class="row" style="margin-top:14px"><div class="grow"><b>Notifications</b><div class="muted">${n === 'granted' ? 'Activées (quand l\'appli est ouverte).' : n === 'denied' ? 'Refusées dans les réglages de l\'iPhone.' : n === 'unsupported' ? 'Installe l\'appli sur l\'écran d\'accueil pour les activer.' : 'Une alerte à chaque début de travail / de pause.'}</div></div>
          ${n === 'default' ? '<button class="btn-ghost" data-act="notif">Activer</button>' : ''}</div>
      </div>
      <h2>Sauvegarde</h2>
      <div class="card">
        <p class="muted">Tes données restent sur ce téléphone, rien n'est envoyé sur Internet.</p>
        <div class="row"><button class="btn-ghost grow" data-act="export">Exporter</button><button class="btn-ghost grow" data-act="import">Importer</button></div>
      </div>`;
  }

  // ---------------------------------------------------------------------------- Écran de blocage (#gate=…)
  function renderGate(encoded) {
    let plan;
    try { plan = C.decodePlan(encoded); } catch (e) { plan = null; }
    $('#tabs').hidden = true;
    const draw = () => {
      const now = Date.now();
      const run = plan && C.ongoing(plan.sessions, now, plan.settings, []);
      const snap = run && C.snapshot(run, now);
      const el = document.createElement('div');
      if (snap && snap.phase === 'work') {
        el.className = 'gate';
        el.innerHTML = `<div class="emoji">🍅</div><h1>Pas maintenant !</h1><p class="sub">Pause dans</p>
          <div class="time">${fmtClock(snap.phaseEnd - now)}</div>
          ${snap.task ? `<p class="sub" style="margin-top:20px">Ta tâche maintenant</p><div class="task">${esc(snap.task)}</div>` : ''}
          <p class="sub" style="margin-top:24px">Pomodoro ${snap.index + 1}/${snap.total} · ${esc(snap.title)}</p>`;
      } else {
        el.className = 'gate free';
        el.innerHTML = `<div class="emoji">☕</div><h1>C'est la pause</h1><p class="sub">Tu peux retourner sur ton appli.</p>`;
      }
      $('#view').replaceChildren(el);
    };
    draw(); setInterval(draw, 1000);
  }

  // ---------------------------------------------------------------------------- Interactions
  document.addEventListener('click', e => {
    const t = e.target.closest('button, [data-go], [data-edit]');
    if (!t) return;
    if (t.dataset.tab) { tab = t.dataset.tab; try { localStorage.setItem(KEY + ':tab', tab); } catch (x) {} render(); scrollTo(0, 0); return; }
    if (t.dataset.go) { tab = t.dataset.go; render(); scrollTo(0, 0); return; }
    if (t.dataset.edit) { const s = S.sessions.find(x => x.id === t.dataset.edit); if (s) openEditor(s); return; }
    if (t.dataset.day && draft) {
      const d = +t.dataset.day; draft.days = draft.days.includes(d) ? draft.days.filter(x => x !== d) : [...draft.days, d].sort();
      renderEditor(); return;
    }
    if (t.dataset.step) {
      const box = t.closest('[data-stepper]'), name = box.dataset.stepper, min = +box.dataset.min, max = +box.dataset.max;
      const clamp = v => Math.min(max, Math.max(min, v)), step = +t.dataset.step;
      if (name === 'manual') { manualCycles = clamp(manualCycles + step); render(); }
      else if (name === 'draft') { draft.cycles = clamp(draft.cycles + step); renderEditor(); }
      else { S.settings[name] = clamp(S.settings[name] + step); save(); render(); }
      return;
    }
    const act = t.dataset.act;
    if (act === 'start') {
      const g = manualGoal.trim();
      S.manual = { startAt: Date.now(), cycles: manualCycles, workMs: S.settings.work * MIN, breakMs: S.settings.brk * MIN,
        title: g || 'Session libre', tasks: Array(manualCycles).fill(g), key: 'manual-' + Date.now() };
      save(); beep(2); render();
    } else if (act === 'stop') {
      if (!confirm('Abandonner la session ?')) return;
      const run = currentRun(Date.now());
      if (run === S.manual) S.manual = null; else if (run) S.skipped = [...S.skipped.slice(-50), run.key];
      save(); render();
    } else if (act === 'new') {
      openEditor({ id: uid(), title: '', days: [1, 2, 3, 4, 5], start: 9 * 60, cycles: 4, tasks: [], enabled: true });
    } else if (act === 'cancel') closeEditor();
    else if (act === 'delete') {
      if (!confirm('Supprimer cette session ?')) return;
      S.sessions = S.sessions.filter(x => x.id !== draft.id); save(); closeEditor();
    } else if (act === 'save') {
      const s = { ...draft, title: draft.title.trim(), tasks: draft.tasks.slice(0, draft.cycles).map(x => x.trim()) };
      const i = S.sessions.findIndex(x => x.id === s.id);
      if (i >= 0) S.sessions[i] = s; else S.sessions.push(s);
      save(); closeEditor();
    } else if (act === 'copy-tokens') copy(shortcutTokens(), 'Liste copiée ✓ Colle-la dans l\'action Texte.');
    else if (act === 'copy-url') copy(gateUrl(), 'Lien copié ✓ Colle-le dans « Ouvrir les URL ».');
    else if (act === 'mark-synced') { S.synced = syncHash(); save(); render(); toast('Parfait, raccourci à jour ✓'); }
    else if (act === 'ics') {
      const a = document.createElement('a');
      a.href = 'data:text/calendar;charset=utf-8,' + encodeURIComponent(C.ics(S.sessions, S.settings));
      a.download = 'pomodoro.ics'; document.body.appendChild(a); a.click(); a.remove();
    } else if (act === 'classic') { S.settings.work = 25; S.settings.brk = 5; save(); render(); }
    else if (act === 'notif') { Notification.requestPermission().then(render); }
    else if (act === 'export') {
      const data = JSON.stringify({ sessions: S.sessions, settings: S.settings }, null, 1);
      if (navigator.share) navigator.share({ title: 'Sauvegarde Pomodoro', text: data }).catch(() => copy(data, 'Sauvegarde copiée ✓'));
      else copy(data, 'Sauvegarde copiée dans le presse-papiers ✓');
    } else if (act === 'import') {
      const txt = prompt('Colle ici ta sauvegarde :');
      if (!txt) return;
      try { const d = JSON.parse(txt); if (!Array.isArray(d.sessions)) throw 0; S.sessions = d.sessions; S.settings = Object.assign({}, S.settings, d.settings); save(); render(); toast('Sauvegarde importée ✓'); }
      catch (x) { toast('Sauvegarde invalide.'); }
    }
  });

  document.addEventListener('input', e => {
    const t = e.target;
    if (t.id === 'goal') manualGoal = t.value;
    else if (draft && t.id === 'd-title') draft.title = t.value;
    else if (draft && t.dataset.task) draft.tasks[+t.dataset.task] = t.value;
  });
  document.addEventListener('change', e => {
    const t = e.target;
    if (draft && t.id === 'd-start' && t.value) { const [h, m] = t.value.split(':').map(Number); draft.start = h * 60 + m; renderEditor(); }
    else if (draft && t.id === 'd-enabled') draft.enabled = t.checked;
    else if (t.dataset.setting) { S.settings[t.dataset.setting] = t.checked; save(); render(); }
  });

  // ---------------------------------------------------------------------------- Boucle
  const gate = location.hash.match(/^#gate=(.+)$/);
  if (gate) { renderGate(gate[1]); }
  else {
    render();
    let lastShape = '';
    setInterval(() => {
      const now = Date.now(), snap = currentSnap(now);
      watchTransitions(snap); syncWakeLock(snap);
      const shape = snap ? snap.key + snap.index + snap.phase : 'idle';
      // Mise à jour légère chaque seconde ; rendu complet seulement si la phase change (pour ne pas casser la saisie).
      if (tab === 'timer' && snap && shape === lastShape && $('#clock')) {
        $('#clock').textContent = fmtClock(snap.phaseEnd - now);
        const bar = $('#bar'), L = +bar.getAttribute('stroke-dasharray');
        bar.setAttribute('stroke-dashoffset', L * Math.min(1, (now - snap.phaseStart) / (snap.phaseEnd - snap.phaseStart)));
      } else if (shape !== lastShape && !draft && !(document.activeElement && document.activeElement.tagName === 'INPUT')) {
        render();
      } else if (shape !== lastShape) {
        return; // rendu reporté : on réessaie à la prochaine seconde
      }
      lastShape = shape;
    }, 1000);
    document.addEventListener('visibilitychange', () => { if (document.visibilityState === 'visible' && !draft) render(); });
  }
  if ('serviceWorker' in navigator) navigator.serviceWorker.register('sw.js').catch(() => {});
})();
