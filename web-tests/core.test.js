const assert = require('assert');
const C = require('../web/core.js');
const st = { work: 25, brk: 5 };
// Vendredi 27/11/2026, heure locale
const at = (d, h, m) => new Date(2026, 10, d, h, m).getTime();
const s = { id: 'a', title: 'Matin', days: [1, 2, 3, 4, 5], start: 540, cycles: 4, tasks: ['Maths', '', 'Anglais'], enabled: true };

let run = C.ongoing([s], at(27, 9, 10), st, []);
let snap = C.snapshot(run, at(27, 9, 10));
assert.equal(snap.phase, 'work'); assert.equal(snap.task, 'Maths'); assert.equal(snap.index, 0);
snap = C.snapshot(run, at(27, 9, 26)); assert.equal(snap.phase, 'break');
snap = C.snapshot(run, at(27, 10, 0)); assert.equal(snap.index, 2); assert.equal(snap.task, 'Anglais');
assert.equal(C.ongoing([s], at(27, 11, 0), st, []), null);
assert.equal(C.ongoing([s], at(27, 9, 10), st, ['a@2026-11-27']), null, 'session sautée');
assert.equal(C.ongoing([s], at(28, 9, 10), st, []), null, 'samedi');
assert.equal(C.nextStart([s], at(27, 10, 0), st).startAt, at(30, 9, 0));

const tok = C.blockedTokens([s], st, 'fr-FR').split(' ');
assert.equal(tok.length, 5 * 4 * 25);
assert(tok.includes('vendredi0900') && tok.includes('vendredi0924') && !tok.includes('vendredi0925') && tok.includes('vendredi0930'));
const late = { ...s, id: 'b', days: [7], start: 23 * 60 + 50, cycles: 1 };
assert(C.blockedTokens([late], st, 'fr-FR').includes('lundi0005'), 'passage de minuit dimanche → lundi');
assert(C.blockedTokens([s], st, 'en-US').includes('friday0900'));

const plan = C.decodePlan(C.encodePlan([{ ...s, title: 'Révisions é🍅' }], st));
assert.equal(plan.sessions[0].title, 'Révisions é🍅'); assert.deepEqual(plan.sessions[0].days, [1, 2, 3, 4, 5]);
assert.equal(C.snapshot(C.ongoing(plan.sessions, at(27, 9, 31), plan.settings, []), at(27, 9, 31)).task, '');

const ics = C.ics([s], st);
assert.equal((ics.match(/BEGIN:VEVENT/g) || []).length, 8);
assert(ics.includes('RRULE:FREQ=WEEKLY;BYDAY=MO,TU,WE,TH,FR'));
console.log('core: tous les tests passent');
