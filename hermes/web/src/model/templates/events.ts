import type { Point } from '../places';
import { ADVANCED, at, both, HERE, message, stage, wait, yaml, type Template } from './shared';

/** What the whole event is worth. Everybody who helped gets a part, those who helped a lot everything. */
const budget = (herone: number) => ({ size: 'event', herone, shares: { 1: 50, 5: 100 } });
const credit = (amount = 1) => ({ key: 'participation', type: 'event_participation', amount });
/** A place that moves along when the start of the event is moved. */
const near = (x: number, z: number, spread = 0) => ({ x: `~${x}`, y: '~0', z: `~${z}`, ...(spread > 0 ? { randomxz: spread } : {}) });
const spawn = (key: string, mob: unknown, location: object, fields: object = {}) => ({ key, type: 'spawn_mob', mob, location, ...fields });
const cleanup = (mobs: unknown[]) => ({ key: 'cleanup', type: 'remove_mob', mobs: [...new Set(mobs)], range: 96 });
const show = (key: string, scenery: string, location: object) => ({ key, type: 'place_scenery', scenery, location });
const again = (seconds: number, repetitions: number, actions: object[]) => ({ key: 'again', type: 'repeat', delay: seconds * 20, repetitions, actions });
const defeat = (key: string, mob: unknown, goal: number, en: string, de: string, participation = 1) => ({ key, type: 'kill_mob', display: both(en, de), mobs: [mob], goal, onProgress: [credit(participation)] });
/** Something to use for some seconds. */
const use = (key: string, location: object, seconds: number, [en, de]: [string, string], [holdEn, holdDe]: [string, string], onComplete: object[], fields: object = {}) =>
  ({ key, type: 'use_prop', location, holdTime: seconds, display: both(en, de), holdTitle: both(holdEn, holdDe), onComplete, ...fields });
/** The event fails when the time is over. */
const deadline = (seconds: number) => ({ key: 'time', type: 'timer', time: seconds });
const CHECK_PLACES = 'Check on the map where everything stands. It is placed around the start.';

function event(name: string, place: Point | undefined, content: Record<string, unknown>) {
  return yaml({ displayName: both(name, name), startLocation: at(place), range: 40, cooldown: 7200, ...content });
}

export const EVENTS: Template[] = [
  {
    id: 'defend', label: 'Defend a place', description: 'Two waves and a leader attack. It fails if too many villagers die.', places: [HERE],
    questions: [{ id: 'enemy', label: 'Attackers', kind: 'mob' }, { id: 'boss', label: 'Leader', kind: 'mob' }, { id: 'villager', label: 'Whom players protect', kind: 'mob' }, { id: 'level', label: 'Level of the attackers', kind: 'number', value: 5 }],
    build: (id, name, { enemy, boss, villager, level }, { place }) => {
      const mobs = [enemy, boss, villager];
      const protect = {
        key: 'protect', type: 'kill_mob', hidden: true, optional: true, mobs: [villager], goal: 3, scopeProgress: 'event',
        onProgress: [message('<red>A villager has been killed!', '<red>Ein Dorfbewohner wurde getötet!')],
        onComplete: [{ key: 'fail', type: 'stop_event', event: id, failed: true }]
      };
      const fight = (mob: unknown, goal: number, en: string, de: string) => ({ key: 'fight', type: 'kill_mob', display: both(en, de), mobs: [mob], goal, onProgress: [credit()] });
      return event(name, place, {
        rewardBudget: budget(100),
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
    id: 'escort', label: 'Escort somebody', description: 'Somebody walks a path in two parts and is ambushed on the way. It fails if they die.', places: [HERE],
    questions: [{ id: 'npc', label: 'Whom players escort', kind: 'mob' }, { id: 'enemy', label: 'Ambushers', kind: 'mob' }, { id: 'level', label: 'Level of the ambushers', kind: 'number', value: 5 }],
    next: 'Set where they walk: each stage has a step for it.',
    build: (id, name, { npc, enemy, level }, { place }) => {
      const tag = `${id.toLowerCase()}_escort`;
      const walk = (x: number) => ({ key: 'walk', type: 'walk_mob', tag, location: near(x, 0), moveHome: true });
      const alive = { key: 'alive', type: 'kill_mob', hidden: true, optional: true, mobs: [npc], goal: 1, scopeProgress: 'event', onComplete: [{ key: 'fail', type: 'stop_event', event: id, failed: true }] };
      const ambush = (key: string, x: number, amount: number) => spawn(key, enemy, near(x, 0, 4), { level, amount });
      const fight = (goal: number) => ({ key: 'fight', type: 'kill_mob', display: both('Defeat the ambushers', 'Besiegt die Wegelagerer'), mobs: [enemy], goal, onProgress: [credit()] });
      return event(name, place, {
        range: 60,
        rewardBudget: budget(100),
        onFail: [message('<red>You could not protect them.', '<red>Ihr konntet sie nicht beschützen.'), cleanup([npc, enemy])],
        stages: [
          { id: 0, onStart: [message('<yellow>Come with me! The road is not safe.', '<yellow>Kommt mit mir! Die Straße ist nicht sicher.'), spawn('traveler', npc, near(0, 0), { tag }), walk(20), ambush('ambush', 26, 4)], objectives: [fight(4), alive] },
          { id: 1, onStart: [walk(40), ambush('ambush', 46, 6)], objectives: [fight(6), alive], onFinish: [message('<green>We made it. Thank you!', '<green>Wir haben es geschafft. Danke!'), cleanup([npc, enemy])] }
        ]
      });
    }
  },
  {
    id: 'collect', label: 'Bring items to somebody', description: 'Somebody needs things, and everybody can help to bring them.', places: [HERE],
    questions: [{ id: 'npc', label: 'Who needs them', kind: 'mob' }, { id: 'item', label: 'Item', kind: 'item' }, { id: 'amount', label: 'How many in total', kind: 'number', value: 10 }],
    build: (_id, name, { npc, item, amount }, { place }) => event(name, place, {
      rewardBudget: budget(60),
      stages: [{
        id: 0,
        onStart: [message('<yellow>Can you help me? I need a few things.', '<yellow>Könnt ihr mir helfen? Ich brauche ein paar Dinge.'), spawn('helper', npc, near(0, 0))],
        objectives: [{ key: 'deliver', type: 'deliver_item', display: both('Bring the items', 'Bringt die Gegenstände'), mob: npc, item, amount: 1, goal: amount, onProgress: [credit()] }],
        onFinish: [message('<green>That is all I need. Thank you!', '<green>Das ist alles, was ich brauche. Danke!'), cleanup([npc])]
      }]
    })
  },
  {
    id: 'rescue', label: 'Free captives', group: ADVANCED, description: 'Players defeat the guards, open the cage and see the captive safely home.', places: [HERE],
    questions: [{ id: 'captive', label: 'Captive', kind: 'mob' }, { id: 'guard', label: 'Guards', kind: 'mob' }, { id: 'hunter', label: 'Pursuers', kind: 'mob' }, { id: 'level', label: 'Level of the enemies', kind: 'number', value: 5 }],
    next: 'Set where the captive has to go in the last stage.',
    build: (id, name, { captive, guard, hunter, level }, { place }) => {
      const tag = `${id.toLowerCase()}_captive`;
      const mobs = [captive, guard, hunter];
      return event(name, place, {
        range: 70,
        rewardBudget: budget(120),
        onFail: [message('<red>The captive did not make it.', '<red>Die gefangene Person hat es nicht geschafft.'), cleanup(mobs)],
        stages: [
          {
            id: 0,
            onStart: [message('<yellow>Somebody calls for help from a cage!', '<yellow>Jemand ruft aus einem Käfig um Hilfe!'), show('cage', 'cage', near(0, 0)), spawn('captive', captive, near(0, 0), { tag, captiveOf: guard }), spawn('guards', guard, near(6, 0, 6), { level, amount: 6 })],
            objectives: [defeat('guards', guard, 6, 'Defeat the guards', 'Besiegt die Wachen')]
          },
          {
            id: 1,
            objectives: [{ key: 'free', type: 'interact_mob', mob: captive, tag, display: both('Free the captive', 'Befreit die gefangene Person'), onComplete: [credit(2)] }],
            onFinish: [message('<green>Thank you! Quick, before they come back.', '<green>Danke! Schnell, bevor sie zurückkommen.'), { key: 'leaves', type: 'remove_mob', mobs: [captive] }]
          },
          {
            id: 2,
            onStart: [wait(10, [message('<red>Pursuers!', '<red>Verfolger!'), spawn('hunters', hunter, near(24, 0, 6), { level, amount: 5 })], 'pursuit')],
            objectives: [{ key: 'home', type: 'escort_mob', mob: captive, level, location: near(3, 0), destination: near(45, 0), display: both('Bring them to safety. They only walk while you are close.', 'Bringt sie in Sicherheit. Sie gehen nur, wenn ihr in der Nähe seid.'), onComplete: [credit(3)] }],
            onFinish: [message('<green>Everybody is safe!', '<green>Alle sind in Sicherheit!'), cleanup(mobs)]
          }
        ]
      });
    }
  },
  {
    id: 'boss', label: 'Boss fight', group: ADVANCED, description: 'Guards first, then a boss who calls for help again and again. It gets tougher with more players and flees when the time is over.', places: [HERE],
    questions: [{ id: 'boss', label: 'Boss', kind: 'mob' }, { id: 'guard', label: 'Guards', kind: 'mob' }, { id: 'level', label: 'Level of the enemies', kind: 'number', value: 10 }, { id: 'minutes', label: 'Minutes for the boss', kind: 'number', value: 6 }],
    build: (_id, name, { boss, guard, level, minutes }, { place }) => event(name, place, {
      range: 48,
      rewardBudget: budget(200),
      onFail: [message('<red>The boss has escaped.', '<red>Der Boss ist entkommen.'), cleanup([boss, guard])],
      stages: [
        {
          id: 0,
          onStart: [message('<yellow>Something powerful is near. Its guards have seen you!', '<yellow>Etwas Mächtiges ist in der Nähe. Seine Wachen haben euch gesehen!'), spawn('guards', guard, near(10, 0, 8), { level, amount: 6 })],
          objectives: [defeat('guards', guard, 6, 'Defeat the guards', 'Besiegt die Wachen')]
        },
        {
          id: 1,
          onStart: [
            { key: 'title', type: 'title', title: both(`<red>${name}`, `<red>${name}`), subtitle: both('The boss appears', 'Der Boss erscheint'), stay: 50 },
            spawn('boss', boss, near(12, 0), { level: Number(level) + 2, scale: 'health', health: 2 }),
            again(40, 8, [message('<red>The boss calls for help!', '<red>Der Boss ruft Verstärkung!'), spawn('helpers', guard, near(0, 0, 24), { level, amount: 3, scale: 'amount', optional: true })])
          ],
          objectives: [defeat('boss', boss, 1, 'Defeat the boss', 'Besiegt den Boss', 5), deadline(Number(minutes) * 60)],
          onFinish: [message('<green>The boss is defeated!', '<green>Der Boss ist besiegt!'), cleanup([boss, guard])]
        }
      ]
    })
  },
  {
    id: 'ritual', label: 'Stop a ritual', group: ADVANCED, description: 'Three altars have to be destroyed, each one is guarded. If players are quick, the leader is weaker.', places: [HERE],
    questions: [{ id: 'cultist', label: 'Followers', kind: 'mob' }, { id: 'leader', label: 'Leader', kind: 'mob' }, { id: 'level', label: 'Level of the enemies', kind: 'number', value: 8 }, { id: 'minutes', label: 'Minutes for the altars', kind: 'number', value: 4 }],
    next: CHECK_PLACES,
    build: (_id, name, { cultist, leader, level, minutes }, { place }) => {
      const quick = (mode: string) => [{ key: 'quick', type: 'event_score', score: 'in_time', value: 1, mode }];
      const altar = (key: string, x: number, z: number) => use(key, near(x, z), 6, ['Destroy an altar', 'Zerstört einen Altar'], ['Destroying', 'Wird zerstört'],
        [credit(2), message('<yellow>An altar falls, its guards appear!', '<yellow>Ein Altar fällt, seine Wächter erscheinen!'), spawn('guards', cultist, near(x, z, 5), { level, amount: 3 })], { block: 'soul_campfire', size: 1.5 });
      return event(name, place, {
        rewardBudget: budget(150),
        onFail: [message('<red>The ritual is complete.', '<red>Das Ritual ist vollendet.'), cleanup([cultist, leader])],
        stages: [
          {
            id: 0,
            onStart: [message('<yellow>Destroy the altars before the ritual is done!', '<yellow>Zerstört die Altäre, bevor das Ritual endet!'), spawn('followers', cultist, near(0, 0, 10), { level, amount: 4 })],
            objectives: [
              altar('first', 16, 0), altar('second', -10, 14), altar('third', -10, -14),
              { ...deadline(Number(minutes) * 60), optional: true, onExpire: [message('<red>Too late! The leader grows stronger.', '<red>Zu spät! Der Anführer wird stärker.')], onComplete: [{ key: 'in_time', type: 'score', score: 'in_time', scope: 'event' }] }
            ]
          },
          {
            id: 1,
            onStart: [
              { ...spawn('weakened', leader, near(0, 0), { level, scale: 'health' }), conditions: quick('at_least') },
              { ...spawn('strengthened', leader, near(0, 0), { level: Number(level) + 2, scale: 'health', health: 1.8, damage: 1.2 }), conditions: quick('unset') }
            ],
            objectives: [defeat('leader', leader, 1, 'Defeat the leader', 'Besiegt den Anführer', 5)],
            onFinish: [message('<green>The ritual is broken!', '<green>Das Ritual ist gebrochen!'), cleanup([cultist, leader])]
          }
        ]
      });
    }
  },
  {
    id: 'repair', label: 'Repair under attack', group: ADVANCED, description: 'Some repair while others hold the attackers off. There is a time limit.', places: [HERE],
    questions: [{ id: 'enemy', label: 'Attackers', kind: 'mob' }, { id: 'level', label: 'Level of the attackers', kind: 'number', value: 5 }, { id: 'minutes', label: 'Time in minutes', kind: 'number', value: 6 }],
    next: CHECK_PLACES,
    build: (_id, name, { enemy, level, minutes }, { place }) => {
      const repair = (key: string, x: number, z: number, broken: string, whole: string, display: [string, string]) =>
        use(key, near(x, z), 8, display, ['Repairing', 'Wird repariert'], [credit(3), show('repaired', whole, near(x, z))], { scenery: broken });
      return event(name, place, {
        rewardBudget: budget(110),
        onFail: [message('<red>There was not enough time to repair everything.', '<red>Die Zeit hat nicht für alles gereicht.'), cleanup([enemy])],
        stages: [{
          id: 0,
          onStart: [message('<yellow>Repair everything, we will be attacked!', '<yellow>Repariert alles, wir werden angegriffen!'), again(35, 8, [message('<red>Attackers!', '<red>Angreifer!'), spawn('attackers', enemy, near(24, 0, 10), { level, amount: 4, scale: 'amount' })])],
          objectives: [
            repair('fence', 10, 4, 'planks_scattered', 'planks', ['Gather the planks', 'Sammelt die Bretter ein']),
            repair('barrel', -8, 8, 'water_barrel_leaking', 'water_barrel', ['Seal the water barrel', 'Dichtet das Wasserfass ab']),
            repair('marker', -4, -11, 'marker_broken', 'marker', ['Repair the signpost', 'Repariert den Wegweiser']),
            { ...defeat('defend', enemy, 32, 'Hold off the attackers', 'Haltet die Angreifer auf'), optional: true },
            deadline(Number(minutes) * 60)
          ],
          onFinish: [message('<green>As good as new!', '<green>So gut wie neu!'), cleanup([enemy])]
        }]
      });
    }
  },
  {
    id: 'hunt', label: 'Chase thieves', group: ADVANCED, description: 'Fast thieves run in all directions and try to flee. Players have to catch them in time.', places: [HERE],
    questions: [{ id: 'thief', label: 'Thieves', kind: 'mob' }, { id: 'victim', label: 'Who was robbed', kind: 'mob' }, { id: 'level', label: 'Level of the thieves', kind: 'number', value: 5 }, { id: 'minutes', label: 'Time in minutes', kind: 'number', value: 4 }],
    build: (_id, name, { thief, victim, level, minutes }, { place }) => event(name, place, {
      range: 60,
      rewardBudget: budget(100),
      onFail: [message('<red>The thieves got away.', '<red>Die Diebe sind entkommen.'), cleanup([thief, victim])],
      stages: [{
        id: 0,
        onStart: [
          message('<yellow>Stop the thieves! They have taken everything.', '<yellow>Haltet die Diebe! Sie haben alles mitgenommen.'), spawn('victim', victim, near(0, 0)),
          ...[[22, 0], [-22, 0], [0, 22], [0, -22]].map(([x, z], index) => spawn(`thieves_${index + 1}`, thief, near(x, z, 6), { level, amount: 2, speed: 1.2, traits: 'flees_once' }))
        ],
        objectives: [defeat('thieves', thief, 8, 'Catch the thieves', 'Fasst die Diebe'), deadline(Number(minutes) * 60)],
        onFinish: [message('<green>You have got everything back. Thank you!', '<green>Ihr habt alles zurückgeholt. Danke!'), cleanup([thief, victim])]
      }]
    })
  },
  {
    id: 'build', label: 'Build something together', group: ADVANCED, description: 'Players bring two kinds of material and then build. No fighting.', places: [HERE],
    questions: [{ id: 'builder', label: 'Who builds', kind: 'mob' }, { id: 'first', label: 'First material', kind: 'item' }, { id: 'second', label: 'Second material', kind: 'item' }, { id: 'amount', label: 'How many of each', kind: 'number', value: 16 }],
    next: 'Choose in the last stage what was built. More can be made in the game with /q scenery.',
    build: (_id, name, { builder, first, second, amount }, { place }) => {
      const deliver = (key: string, item: unknown, en: string, de: string) => ({ key, type: 'deliver_item', display: both(en, de), mob: builder, item, amount: 1, goal: amount, onProgress: [credit()] });
      const work = (key: string, x: number, z: number) => use(key, near(x, z), 10, ['Help to build', 'Helft beim Bauen'], ['Building', 'Wird gebaut'], [credit(3)], { scenery: 'planks' });
      return event(name, place, {
        rewardBudget: budget(120),
        stages: [
          {
            id: 0,
            onStart: [message('<yellow>We want to build something here. Do you have material?', '<yellow>Wir wollen hier etwas bauen. Habt ihr Material?'), spawn('builder', builder, near(0, 0)), show('site', 'planks_scattered', near(6, 0))],
            objectives: [deliver('first', first, 'Bring the first material', 'Bringt das erste Material'), deliver('second', second, 'Bring the second material', 'Bringt das zweite Material')]
          },
          { id: 1, onStart: [message('<yellow>That is enough. Give us a hand!', '<yellow>Das reicht. Packt mit an!')], objectives: [work('left', 6, 5), work('middle', 9, 0), work('right', 6, -5)] },
          {
            id: 2,
            onStart: [show('building', 'supply_post', near(6, 0)), message('<green>It is done! Thank you all.', '<green>Es ist geschafft! Danke euch allen.')],
            objectives: [{ key: 'admire', type: 'wait', duration: 10, display: both('Finished', 'Fertig') }],
            onFinish: [cleanup([builder])]
          }
        ]
      });
    }
  },
  {
    id: 'search', label: 'Search for clues', group: ADVANCED, description: 'Hidden clues lead to a culprit. Players are not shown where the clues are.', places: [HERE],
    questions: [{ id: 'witness', label: 'Who asks for help', kind: 'mob' }, { id: 'culprit', label: 'Culprit', kind: 'mob' }, { id: 'level', label: 'Level of the culprit', kind: 'number', value: 6 }],
    next: `${CHECK_PLACES} Write what the clues tell.`,
    build: (_id, name, { witness, culprit, level }, { place }) => {
      const clue = (key: string, x: number, z: number, block: string, en: string, de: string) =>
        use(key, near(x, z), 3, ['Find a clue', 'Findet einen Hinweis'], ['Searching', 'Wird untersucht'], [credit(2), message(`<gray><italic>${en}`, `<gray><italic>${de}`)], { block, size: 0.6, guide: false });
      return event(name, place, {
        rewardBudget: budget(100),
        onFail: [cleanup([witness, culprit])],
        stages: [
          {
            id: 0,
            onStart: [message('<yellow>Something bad happened here last night. Look around!', '<yellow>Hier ist letzte Nacht etwas Schlimmes passiert. Seht euch um!'), spawn('witness', witness, near(0, 0))],
            objectives: [clue('first', 14, 6, 'bone_block', 'Fresh footprints lead away from here.', 'Frische Fußspuren führen von hier weg.'), clue('second', -12, 10, 'red_wool', 'A torn piece of cloth.', 'Ein abgerissenes Stück Stoff.'), clue('third', -6, -15, 'skeleton_skull', 'Somebody has hidden here.', 'Hier hat sich jemand versteckt.')]
          },
          {
            id: 1,
            onStart: [message('<red>You know too much!', '<red>Ihr wisst zu viel!'), spawn('culprit', culprit, near(16, 0), { level, scale: 'health', health: 1.5 })],
            objectives: [defeat('culprit', culprit, 1, 'Defeat the culprit', 'Besiegt den Täter', 3)],
            onFinish: [message('<green>So that is what happened. Thank you!', '<green>Das war es also. Danke!'), cleanup([witness, culprit])]
          }
        ]
      });
    }
  },
  {
    id: 'decision', label: 'Fight and decide', group: ADVANCED, description: 'After the fight players choose one of two endings with different rewards.', places: [HERE],
    questions: [{ id: 'enemy', label: 'Enemies', kind: 'mob' }, { id: 'item', label: 'What players can keep', kind: 'item' }, { id: 'level', label: 'Level of the enemies', kind: 'number', value: 5 }],
    next: 'Write what players decide about.',
    build: (_id, name, { enemy, item, level }, { place }) => {
      const helpers = (actions: object[]) => ({ key: 'helpers', type: 'run_as', mode: 'event_participants', value: 1, actions });
      const choose = (key: string, x: number, scenery: string, display: [string, string], actions: object[]) => use(key, near(x, 6), 3, display, ['Deciding', 'Wird entschieden'], [...actions, stage(2)], { scenery, optional: true });
      return event(name, place, {
        rewardBudget: budget(100),
        stages: [
          { id: 0, onStart: [message('<yellow>They have stolen supplies. Get them back!', '<yellow>Sie haben Vorräte gestohlen. Holt sie zurück!'), spawn('enemies', enemy, near(10, 0, 6), { level, amount: 8 })], objectives: [defeat('enemies', enemy, 8, 'Defeat the enemies', 'Besiegt die Feinde')] },
          {
            id: 1,
            onStart: [message('<yellow>What happens to the supplies?', '<yellow>Was geschieht mit den Vorräten?')],
            objectives: [
              { key: 'decide', type: 'impossible', display: both('Decide together', 'Entscheidet gemeinsam') },
              choose('keep', -5, 'treasure', ['Keep them', 'Behalten'], [message('<gold>You share the supplies among yourselves.', '<gold>Ihr teilt die Vorräte unter euch auf.'), helpers([{ key: 'item', type: 'give_item', item }])]),
              choose('return', 5, 'supplies', ['Give them back', 'Zurückgeben'], [message('<green>The people here will not forget this.', '<green>Das werden euch die Leute hier nicht vergessen.'), helpers([{ key: 'experience', type: 'give_experience', size: 'side_quest' }])])
            ]
          },
          { id: 2, objectives: [{ key: 'end', type: 'wait', duration: 5, display: both('The decision is made', 'Die Entscheidung ist gefallen') }] }
        ]
      });
    }
  }
];
