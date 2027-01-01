const assert = require('assert');
const B = require('../app/src/main/assets/core.js');
const now = new Date(2027, 0, 1, 10, 0).getTime(); // Friday
const kind = t => B.classify(t, now).kind;
const due = t => new Date(B.parseDue(t, now).due);

for (const [text, k] of [
  ['Remind me to call Sara tomorrow at 3pm', 'task'], ['I need to pay the supplier on Monday', 'task'],
  ["I’ll send the invoice", 'task'], ['Maybe I should start a newsletter', 'thought'],
  ['I might need to hire someone', 'thought'], ['What if we sold coffee online', 'idea'],
  ["I don't need to call him anymore", 'note'], ['I decided to drop the second shop', 'decision'],
  ["I haven't decided yet", 'note'], ['What did I say about rent?', 'question'],
  ['I want to travel more', 'thought'], ['Sales were good this week', 'note'],
]) assert.strictEqual(kind(text), k, text);

assert.strictEqual(due('call tomorrow at 3pm').getDate(), 2);
assert.strictEqual(due('call tomorrow at 3pm').getHours(), 15);
assert.strictEqual(due('pay on Monday').getDate(), 4);
assert.strictEqual(due('report due 5 January').getDate(), 5);
assert.strictEqual(due('in 2 hours').getHours(), 12);
assert.strictEqual(due('at 8am').getDate(), 2);           // already passed today
assert.strictEqual(B.parseDue('31 February', now).due, null);
assert.strictEqual(B.parseDue('I may go', now).due, null);

const s = B.empty();
B.handle(s, 'New project: Coffee', now);
B.handle(s, 'I need to order coffee beans tomorrow', now);
assert.strictEqual(s.items[0].project, s.projects[0].id);
assert.strictEqual(B.reminders(s, now).filter(r => r.heading === 'Reminder').length, 1);
assert.match(B.handle(s, 'What are my tasks tomorrow?', now).reply, /coffee beans/i);
assert.strictEqual(B.search(s, 'bean order', 5).length, 1);
B.handle(s, 'I finished order coffee beans', now);
assert.strictEqual(s.items[0].status, 'done');
B.handle(s, 'I have to renew the licence', now);
assert(B.insights(s, now + 3 * 864e5).some(g => /no date/.test(g.title)));
assert.strictEqual(B.restore(JSON.stringify(s)).items.length, s.items.length);
assert.throws(() => B.restore('{}'));
console.log('All core tests passed');

// Amharic, Ethiopian clock, Telegram, briefing, editing
assert.strictEqual(kind('ነገ ጠዋት 3 ሰዓት ለሳራ መደወል አለብኝ'), 'task');
assert.strictEqual(due('ነገ ጠዋት 3 ሰዓት').getHours(), 9);
assert.strictEqual(due('ነገ ከሰዓት 9 ሰዓት').getHours(), 15);
assert.strictEqual(due('ዛሬ ማታ 1 ሰዓት').getHours(), 19);
assert.strictEqual(due('በማክሰኞ').getDay(), 2);
assert.strictEqual(B.parseDue('ይህ ነገር ጥሩ ነው', now).due, null);
assert.strictEqual(kind('ምናልባት ሱቅ መክፈት አለብኝ'), 'thought');
assert.strictEqual(kind('ቤቱን ለመሸጥ ወስኛለሁ'), 'decision');
assert.strictEqual(kind('ስለ ኪራይ ምን አልኩ?'), 'question');
const t = B.empty();
B.telegram(t, 'Remind me to call Sara today at 5pm', now);
const id = t.items[0].id;
assert.match(B.telegram(t, '/tasks', now), new RegExp('#' + id));
assert.match(B.briefing(t, now), /Call Sara/);
assert(B.reminders(t, now).some(r => r.heading === 'Daily briefing'));
assert.strictEqual(new Set(B.reminders(t, now).map(r => r.id)).size, B.reminders(t, now).length);
B.edit(t, id, {title: 'call Hana', due: null});
assert.strictEqual(t.items[0].title, 'call Hana');
assert.strictEqual(t.items[0].due, null);
assert.match(B.telegram(t, '/done ' + id, now), /Done/);
assert.strictEqual(B.restore('{"version":1,"seq":0,"items":[],"projects":[],"chat":[]}').settings.briefing, '07:30');
console.log('All v1.0 tests passed');

const g = B.empty();
assert.strictEqual(B.handle(g, 'Hello!', now).info.kind, 'chat');
assert.strictEqual(B.handle(g, 'ሰላም', now).info.kind, 'chat');
assert.strictEqual(g.items.length, 0);
console.log('Greeting tests passed');

const q = B.empty();
B.handle(q, 'Remind me to call Sara tomorrow at 3pm', now);
assert.strictEqual(q.items[0].title, 'Call Sara');
console.log('Title test passed');

const k = B.empty();
assert.match(B.handle(k, 'how could the ai knows abt me ?', now).reply, /only know what you tell me/);
k.settings.about = 'I run a coffee shop';
assert.match(B.handle(k, 'What do you know about me?', now).reply, /coffee shop/);
assert.match(B.context(k, 'hello', now), /coffee shop/);
assert.strictEqual(k.items.length, 0);
console.log('About-you tests passed');
