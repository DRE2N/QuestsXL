import { stringify } from 'yaml';
import type { Point } from './places';

export type Answers = Record<string, string | number>;
export type Question = { id: string; label: string; kind: 'mob' | 'item' | 'number' | 'dialogue'; value?: number; optional?: boolean };
export type Template = {
  id: string; label: string; description: string;
  questions: Question[];
  /** Whether the content happens at one place that has to be chosen. */
  place?: boolean;
  /** What is left to do after the file was created. */
  next?: string;
  build: (id: string, name: string, answers: Answers, place: Point | null) => string;
};

const both = (en: string, de: string) => `en=${en}; de=${de}`;
const message = (en: string, de: string, key = 'message') => ({ key, type: 'message', message: both(en, de) });
const money = (amount: number) => ({ key: 'money', type: 'give_currency', currency: 'herone', amount });
const experience = (size: string) => ({ key: 'experience', type: 'give_experience', size });
const credit = (amount = 1) => ({ key: 'participation', type: 'event_participation', amount });
/** A place that moves along when the start of the event is moved. */
const near = (x: number, z: number, spread = 0) => ({ x: `~${x}`, y: '~0', z: `~${z}`, ...(spread > 0 ? { randomxz: spread } : {}) });
const spawn = (key: string, mob: unknown, location: object, fields: object = {}) => ({ key, type: 'spawn_mob', mob, location, ...fields });
const cleanup = (mobs: unknown[]) => ({ key: 'cleanup', type: 'remove_mob', mobs: [...new Set(mobs)], range: 96 });

function event(name: string, place: Point | null, content: Record<string, unknown>) {
  return stringify({
    displayName: both(name, name), startLocation: place ? { world: place.world, x: place.x, y: place.y, z: place.z } : { world: 'Erethon', x: 0, y: 64, z: 0 },
    range: 40, cooldown: 7200, giveAllRewards: false, ...content
  }, { lineWidth: 0 });
}

const EVENTS: Template[] = [
  {
    id: 'defend', label: 'Defend a place', description: 'Two waves and a leader attack. It fails if too many villagers die.', place: true,
    questions: [{ id: 'enemy', label: 'Attackers', kind: 'mob' }, { id: 'boss', label: 'Leader', kind: 'mob' }, { id: 'villager', label: 'Whom players protect', kind: 'mob' }, { id: 'level', label: 'Level of the attackers', kind: 'number', value: 5 }],
    build: (id, name, { enemy, boss, villager, level }, place) => {
      const mobs = [enemy, boss, villager];
      const protect = {
        key: 'protect', type: 'kill_mob', hidden: true, optional: true, mobs: [villager], goal: 3, scopeProgress: 'event',
        onProgress: [message('<red>A villager has been killed!', '<red>Ein Dorfbewohner wurde getötet!')],
        onComplete: [{ key: 'fail', type: 'stop_event', event: id, failed: true }]
      };
      const fight = (mob: unknown, goal: number, en: string, de: string) => ({ key: 'fight', type: 'kill_mob', display: both(en, de), mobs: [mob], goal, onProgress: [credit()] });
      return event(name, place, {
        rewards: { 1: [money(50), experience('small')], 5: [money(100), experience('event')] },
        onFail: [message('<red>Too many villagers have died. The attackers win.', '<red>Zu viele Dorfbewohner sind gefallen. Die Angreifer siegen.'), cleanup(mobs)],
        stages: [
          {
            id: 0,
            onStart: [message('<yellow>Attackers are coming! Protect the villagers.', '<yellow>Angreifer kommen! Beschützt die Dorfbewohner.'), spawn('villagers', villager, near(0, 0, 4), { amount: 5 }), spawn('first_wave', enemy, near(18, 0, 4), { level, amount: 6 })],
            objectives: [fight(enemy, 6, 'Defeat the attackers', 'Besiegt die Angreifer'), protect]
          },
          {
            id: 1,
            onStart: [message('<red>More attackers come from the other side!', '<red>Weitere Angreifer kommen von der anderen Seite!'), spawn('second_wave', enemy, near(-18, 0, 4), { level, amount: 8 })],
            objectives: [fight(enemy, 8, 'Defeat the second wave', 'Besiegt die zweite Welle'), protect]
          },
          {
            id: 2,
            onStart: [spawn('leader', boss, near(18, 0), { level: Number(level) + 2 })],
            objectives: [{ ...fight(boss, 1, 'Defeat the leader', 'Besiegt den Anführer'), onProgress: [credit(5)] }, protect],
            onFinish: [message('<green>The place is safe!', '<green>Der Ort ist sicher!'), cleanup(mobs)]
          }
        ]
      });
    }
  },
  {
    id: 'escort', label: 'Escort somebody', description: 'Somebody walks a path in two parts and is ambushed on the way. It fails if they die.', place: true,
    questions: [{ id: 'npc', label: 'Whom players escort', kind: 'mob' }, { id: 'enemy', label: 'Ambushers', kind: 'mob' }, { id: 'level', label: 'Level of the ambushers', kind: 'number', value: 5 }],
    next: 'Set where they walk: each stage has a step for it.',
    build: (id, name, { npc, enemy, level }, place) => {
      const tag = `${id.toLowerCase()}_escort`;
      const walk = (x: number) => ({ key: 'walk', type: 'walk_mob', tag, location: near(x, 0), moveHome: true });
      const alive = { key: 'alive', type: 'kill_mob', hidden: true, optional: true, mobs: [npc], goal: 1, scopeProgress: 'event', onComplete: [{ key: 'fail', type: 'stop_event', event: id, failed: true }] };
      const ambush = (key: string, x: number, amount: number) => spawn(key, enemy, near(x, 0, 4), { level, amount });
      const fight = (goal: number) => ({ key: 'fight', type: 'kill_mob', display: both('Defeat the ambushers', 'Besiegt die Wegelagerer'), mobs: [enemy], goal, onProgress: [credit()] });
      return event(name, place, {
        range: 60,
        rewards: { 1: [money(50), experience('small')], 5: [money(100), experience('event')] },
        onFail: [message('<red>You could not protect them.', '<red>Ihr konntet sie nicht beschützen.'), cleanup([npc, enemy])],
        stages: [
          { id: 0, onStart: [message('<yellow>Come with me! The road is not safe.', '<yellow>Kommt mit mir! Die Straße ist nicht sicher.'), spawn('traveler', npc, near(0, 0), { tag }), walk(20), ambush('ambush', 26, 4)], objectives: [fight(4), alive] },
          { id: 1, onStart: [walk(40), ambush('ambush', 46, 6)], objectives: [fight(6), alive], onFinish: [message('<green>We made it. Thank you!', '<green>Wir haben es geschafft. Danke!'), cleanup([npc, enemy])] }
        ]
      });
    }
  },
  {
    id: 'collect', label: 'Bring items to somebody', description: 'Somebody needs things, and everybody can help to bring them.', place: true,
    questions: [{ id: 'npc', label: 'Who needs them', kind: 'mob' }, { id: 'item', label: 'Item', kind: 'item' }, { id: 'amount', label: 'How many in total', kind: 'number', value: 10 }],
    build: (_id, name, { npc, item, amount }, place) => event(name, place, {
      rewards: { 1: [money(30), experience('small')], 5: [money(60), experience('event')] },
      stages: [{
        id: 0,
        onStart: [message('<yellow>Can you help me? I need a few things.', '<yellow>Könnt ihr mir helfen? Ich brauche ein paar Dinge.'), spawn('helper', npc, near(0, 0))],
        objectives: [{ key: 'deliver', type: 'deliver_item', display: both('Bring the items', 'Bringt die Gegenstände'), mob: npc, item, amount: 1, goal: amount, onProgress: [credit()] }],
        onFinish: [message('<green>That is all I need. Thank you!', '<green>Das ist alles, was ich brauche. Danke!'), cleanup([npc])]
      }]
    })
  }
];

const quest = (name: string, description: [string, string], content: Record<string, unknown>) => stringify({ displayName: both(name, name), description: both(...description), ...content }, { lineWidth: 0 });

const QUESTS: Template[] = [
  {
    id: 'talk', label: 'Talk to somebody', description: 'Players look for an NPC and get a reward when they talk to them.',
    questions: [{ id: 'npc', label: 'Whom they look for', kind: 'mob' }, { id: 'dialogue', label: 'Conversation', kind: 'dialogue', optional: true }],
    build: (_id, name, { npc, dialogue }) => quest(name, ['Somebody wants to talk to you.', 'Jemand möchte mit dir sprechen.'], {
      stages: [{
        id: 0,
        objectives: [{ key: 'talk', type: 'interact_mob', display: both('Talk to them', 'Sprich mit ihnen'), mob: npc, ...(dialogue ? { onComplete: [{ key: 'dialogue', type: 'play_dialogue', dialogue }] } : {}) }],
        onFinish: [message('<green>Thank you for coming!', '<green>Danke, dass du gekommen bist!'), money(25), experience('small')]
      }]
    })
  },
  {
    id: 'deliver', label: 'Fetch something', description: 'Players bring items to an NPC.',
    questions: [{ id: 'npc', label: 'Who needs it', kind: 'mob' }, { id: 'item', label: 'Item', kind: 'item' }, { id: 'amount', label: 'How many', kind: 'number', value: 5 }],
    build: (_id, name, { npc, item, amount }) => quest(name, ['Bring what is needed.', 'Bringe, was gebraucht wird.'], {
      stages: [{
        id: 0,
        objectives: [{ key: 'deliver', type: 'deliver_item', display: both('Bring the items', 'Bringe die Gegenstände'), mob: npc, item, amount }],
        onFinish: [message('<green>Just what I needed!', '<green>Genau, was ich brauchte!'), money(40), experience('side_quest')]
      }]
    })
  },
  {
    id: 'daily', label: 'Daily quest', description: 'Players defeat a number of enemies.',
    questions: [{ id: 'enemy', label: 'Enemies', kind: 'mob' }, { id: 'amount', label: 'How many', kind: 'number', value: 10 }],
    next: 'Add it to the daily quests under Periodic quests, so that players can get it.',
    build: (_id, name, { enemy, amount }) => stringify({
      displayName: both(`[Daily] ${name}`, `[Täglich] ${name}`), description: both('Defeat the enemies.', 'Besiege die Feinde.'),
      stages: [{
        id: 0,
        objectives: [{ key: 'defeat', type: 'kill_mob', display: both('Enemies defeated', 'Feinde besiegt'), mobs: [enemy], goal: amount }],
        onFinish: [message('<green>Daily quest completed!', '<green>Tägliche Quest abgeschlossen!'), money(20), experience('small')]
      }]
    }, { lineWidth: 0 })
  }
];

export const TEMPLATES: Record<string, Template[]> = { events: EVENTS, quests: QUESTS };
