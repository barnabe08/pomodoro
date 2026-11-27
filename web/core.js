// Logique pure (sans DOM) : planning, phases, export raccourci et calendrier.
// Jours ISO : 1 = lundi … 7 = dimanche.
(function (root) {
  const MIN = 60000;

  const isoDay = d => ((d.getDay() + 6) % 7) + 1;
  const pad = n => String(n).padStart(2, '0');
  const fmtMin = m => { m = ((m % 1440) + 1440) % 1440; return pad(Math.floor(m / 60)) + ':' + pad(m % 60); };
  const dateKey = d => d.getFullYear() + '-' + pad(d.getMonth() + 1) + '-' + pad(d.getDate());
  const startOn = (s, day) => { const d = new Date(day); d.setHours(0, 0, 0, 0); d.setMinutes(s.start); return d.getTime(); };
  const taskFor = (tasks, i) => ((tasks || [])[i] || '').trim();

  /** Une "run" = { startAt, cycles, workMs, breakMs, title, tasks, key } */
  function snapshot(run, now) {
    if (!run || run.cycles <= 0) return null;
    const cyc = run.workMs + run.breakMs, end = run.startAt + run.cycles * cyc;
    if (now < run.startAt || now >= end) return null;
    const off = now - run.startAt, i = Math.floor(off / cyc), within = off % cyc, cs = run.startAt + i * cyc;
    const work = within < run.workMs;
    return {
      phase: work ? 'work' : 'break', index: i, total: run.cycles, title: run.title, key: run.key,
      phaseStart: work ? cs : cs + run.workMs, phaseEnd: work ? cs + run.workMs : cs + cyc, end,
      task: taskFor(run.tasks, i), nextTask: i + 1 < run.cycles ? taskFor(run.tasks, i + 1) : '',
    };
  }

  function runFor(s, startAt, st) {
    return { startAt, cycles: s.cycles, workMs: st.work * MIN, breakMs: st.brk * MIN,
      title: s.title || 'Session', tasks: s.tasks || [], key: s.id + '@' + dateKey(new Date(startAt)) };
  }

  /** Session planifiée en cours à `now` (veille incluse pour celles qui passent minuit). */
  function ongoing(sessions, now, st, skipped) {
    const today = new Date(now);
    for (const s of sessions) {
      if (!s.enabled || s.cycles <= 0) continue;
      for (const back of [0, 1]) {
        const day = new Date(today); day.setDate(day.getDate() - back);
        if (!s.days.includes(isoDay(day))) continue;
        const run = runFor(s, startOn(s, day), st);
        if (skipped && skipped.includes(run.key)) continue;
        if (snapshot(run, now)) return run;
      }
    }
    return null;
  }

  function nextStart(sessions, now, st) {
    let best = null;
    for (const s of sessions) {
      if (!s.enabled || !s.days.length || s.cycles <= 0) continue;
      for (let k = 0; k <= 7; k++) {
        const day = new Date(now); day.setDate(day.getDate() + k);
        if (!s.days.includes(isoDay(day))) continue;
        const t = startOn(s, day);
        if (t <= now) continue;
        if (!best || t < best.startAt) best = { session: s, startAt: t };
        break;
      }
    }
    return best;
  }

  /** Noms des jours tels que les écrit l'iPhone dans le format « EEEE » (lundi, mardi…). */
  function dayNames(locale) {
    const f = new Intl.DateTimeFormat(locale, { weekday: 'long' });
    // 1er janvier 2024 = lundi
    return [1, 2, 3, 4, 5, 6, 7].map(d => f.format(new Date(2024, 0, d)).toLowerCase());
  }

  /**
   * Liste de toutes les minutes bloquées de la semaine, ex. "vendredi0900 vendredi0901 …".
   * Le raccourci iOS compare simplement l'heure actuelle (format EEEEHHmm) à cette liste.
   */
  function blockedTokens(sessions, st, locale) {
    const names = dayNames(locale), out = new Set();
    for (const s of sessions) {
      if (!s.enabled) continue;
      for (const d of s.days) for (let i = 0; i < s.cycles; i++) {
        const from = s.start + i * (st.work + st.brk);
        for (let m = from; m < from + st.work; m++) {
          const dd = ((d - 1 + Math.floor(m / 1440)) % 7 + 7) % 7;
          const mm = ((m % 1440) + 1440) % 1440;
          out.add(names[dd] + pad(Math.floor(mm / 60)) + pad(mm % 60));
        }
      }
    }
    return [...out].join(' ');
  }

  // --- Encodage du planning dans l'URL de l'écran de blocage ---------------------------------
  function encodePlan(sessions, st) {
    const data = { w: st.work, b: st.brk, s: sessions.filter(s => s.enabled)
      .map(s => [s.title || '', s.days.join(''), s.start, s.cycles, (s.tasks || []).slice(0, s.cycles)]) };
    const bytes = new TextEncoder().encode(JSON.stringify(data));
    let bin = ''; bytes.forEach(b => bin += String.fromCharCode(b));
    return btoa(bin).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, '');
  }
  function decodePlan(str) {
    const bin = atob(str.replace(/-/g, '+').replace(/_/g, '/'));
    const data = JSON.parse(new TextDecoder().decode(Uint8Array.from(bin, c => c.charCodeAt(0))));
    return {
      settings: { work: data.w, brk: data.b },
      sessions: data.s.map((a, i) => ({ id: 'g' + i, title: a[0], days: a[1].split('').map(Number),
        start: a[2], cycles: a[3], tasks: a[4], enabled: true })),
    };
  }

  // --- Export calendrier (.ics) : l'iPhone sonne à chaque début de travail / pause -----------
  function ics(sessions, st) {
    const BY = ['MO', 'TU', 'WE', 'TH', 'FR', 'SA', 'SU'];
    const esc = t => String(t).replace(/\\/g, '\\\\').replace(/;/g, '\;').replace(/,/g, '\\,').replace(/\n/g, '\\n');
    const stamp = new Date().toISOString().replace(/[-:]/g, '').replace(/\.\d+/, '');
    const local = d => d.getFullYear() + pad(d.getMonth() + 1) + pad(d.getDate()) + 'T' + pad(d.getHours()) + pad(d.getMinutes()) + '00';
    const L = ['BEGIN:VCALENDAR', 'VERSION:2.0', 'PRODID:-//Pomodoro//FR', 'CALSCALE:GREGORIAN', 'X-WR-CALNAME:Pomodoro'];
    for (const s of sessions) {
      if (!s.enabled || !s.days.length) continue;
      // Premier jour concerné à partir d'aujourd'hui
      const first = new Date(); first.setHours(0, 0, 0, 0);
      while (!s.days.includes(isoDay(first))) first.setDate(first.getDate() + 1);
      const rule = 'RRULE:FREQ=WEEKLY;BYDAY=' + s.days.slice().sort().map(d => BY[d - 1]).join(',');
      for (let i = 0; i < s.cycles; i++) {
        const w0 = new Date(first); w0.setMinutes(s.start + i * (st.work + st.brk));
        const w1 = new Date(w0.getTime() + st.work * MIN), b1 = new Date(w1.getTime() + st.brk * MIN);
        const task = taskFor(s.tasks, i), title = s.title || 'Session';
        const ev = (uid, a, b, summary, alarm) => L.push('BEGIN:VEVENT', 'UID:' + uid + '@pomodoro', 'DTSTAMP:' + stamp,
          'DTSTART:' + local(a), 'DTEND:' + local(b), rule, 'SUMMARY:' + esc(summary),
          'BEGIN:VALARM', 'ACTION:DISPLAY', 'DESCRIPTION:' + esc(alarm), 'TRIGGER:PT0M', 'END:VALARM', 'END:VEVENT');
        ev(s.id + '-w' + i, w0, w1, '🍅 ' + (task || title) + ' (' + (i + 1) + '/' + s.cycles + ')',
          'Au travail : ' + (task || title));
        ev(s.id + '-b' + i, w1, b1, '☕ Pause',
          i + 1 < s.cycles ? 'Pause ! Ensuite : ' + (taskFor(s.tasks, i + 1) || title) : 'Session terminée 🎉');
      }
    }
    L.push('END:VCALENDAR');
    return L.join('\r\n');
  }

  const api = { MIN, isoDay, fmtMin, dateKey, snapshot, runFor, ongoing, nextStart, dayNames, blockedTokens,
    encodePlan, decodePlan, ics, taskFor };
  if (typeof module !== 'undefined') module.exports = api; else root.Core = api;
})(this);
