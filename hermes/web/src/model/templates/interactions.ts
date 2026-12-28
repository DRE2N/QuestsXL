import { at, both, experience, HERE, message, money, sound, wait, yaml, type Places, type Template } from './shared';

const SECRETS = 'Secrets';
const WAYS = 'Doors and ways';
const TASKS = 'Tasks';

const interaction = (id: string, place: Places[string], radius: number, repeatable: boolean, objectives: object[]) => yaml({ [id]: { ...at(place), radius, repeatable, objectives } });
const has = (score: string, mode: 'exactly' | 'at_least', value: number, key = 'score') => ({ key, type: 'player_score', score, value, mode });
/** Lets a character do it only once. */
const once = (score: string) => ({ condition: has(score, 'exactly', 0, 'once'), action: { key: 'done', type: 'score', score, operation: 'set', value: 1 } });
const inside = (place: Places[string], range: number) => ({ key: 'near', type: 'location', location: at(place), range });
const block = (key: string, place: Places[string], fields: object) => ({ key, type: 'block_interact', location: at(place), guide: false, ...fields });
const setBlock = (key: string, place: Places[string], up: number, material: string) => ({ key, type: 'set_block', location: at(place, up), material });
const door = (place: Places[string], material: string) => [setBlock('lower', place, 0, material), setBlock('upper', place, 1, material)];
/** Opens a door of two blocks for some seconds. */
const openDoor = (place: Places[string], material: unknown, seconds: unknown) => [
  sound('block.piston.extend'), ...door(place, 'AIR'),
  wait(Number(seconds), [sound('block.piston.contract'), ...door(place, String(material).replace(/^minecraft:/, '').toUpperCase())], 'close')
];
const discovery = (name: string) => message(`<gray>Discovery: <gold>${name}`, `<gray>Entdeckung: <gold>${name}`, 'discovery');
const DOOR = { id: 'door', label: 'Door (lower block)', block: true };
const SWITCH = { id: 'place', label: 'Switch', block: true };

export const INTERACTIONS: Template[] = [
  {
    id: 'discovery', label: 'Secret place', group: SECRETS, description: 'Players find a hidden place and learn its story. Once for each character.', places: [HERE],
    questions: [{ id: 'range', label: 'How close players have to get', kind: 'number', value: 5 }],
    next: 'Write the story of the place.',
    build: (id, name, { range }, { place }) => interaction(id, place, Number(range) + 10, false, [{
      key: 'find', type: 'location', location: at(place), range, guide: false,
      onComplete: [sound('entity.player.levelup'), discovery(name), message('<gray><italic>The story of this place.', '<gray><italic>Die Geschichte dieses Ortes.', 'story'), experience('small')]
    }])
  },
  {
    id: 'night', label: 'Only at night', group: SECRETS, description: 'A secret that shows itself only at night. By day there is a hint.', places: [HERE],
    questions: [{ id: 'item', label: 'Reward', kind: 'item', optional: true }],
    build: (id, name, { item }, { place }) => interaction(id, place, 16, false, [block('night', place, {
      conditions: [{ key: 'night', type: 'minecraft_time', minTime: 13000, maxTime: 23000 }],
      onConditionFail: [message('<gray><italic>Under the light of the sun nothing happens.', '<gray><italic>Im Licht der Sonne geschieht nichts.')],
      onComplete: [sound('block.amethyst_block.resonate'), discovery(name), message('<gray><italic>In the moonlight signs appear on the stone.', '<gray><italic>Im Mondlicht erscheinen Zeichen auf dem Stein.', 'story'), ...(item ? [{ key: 'item', type: 'give_item', item }] : []), experience('small')]
    })])
  },
  {
    id: 'collection', label: 'Part of a collection', group: SECRETS, description: 'One of several hidden things. Whoever finds them all gets a reward. Create one for each part.', places: [{ ...HERE, block: true }],
    questions: [{ id: 'set', label: 'Name of the collection', kind: 'text' }, { id: 'total', label: 'How many parts there are', kind: 'number', value: 5 }, { id: 'item', label: 'Reward for all parts', kind: 'item' }],
    next: 'Create the other parts with the same name and number.',
    build: (id, name, { set, total, item }, { place }) => {
      const score = `collection_${String(set).toLowerCase().replace(/[^a-z0-9]+/g, '_')}`;
      const complete = (key: string, action: object) => ({ ...action, key, conditions: [has(score, 'at_least', Number(total))] });
      return interaction(id, place, 16, false, [block('find', place, {
        onComplete: [
          sound('block.amethyst_block.chime'), discovery(name), { key: 'count', type: 'score', score },
          message(`<gray>This belongs to the collection <white>${set}<gray>. It has ${total} parts.`, `<gray>Das gehört zur Sammlung <white>${set}<gray>. Sie hat ${total} Teile.`, 'collection'),
          complete('all_found', message(`<gold>Collection complete: ${set}!`, `<gold>Sammlung vollständig: ${set}!`)), complete('reward', { type: 'give_item', item }), complete('experience', experience('side_quest'))
        ]
      })]);
    }
  },
  {
    id: 'offering', label: 'Offering', group: SECRETS, description: 'Players drop an item at a certain place and get something for it. Once for each character.', places: [HERE],
    questions: [{ id: 'offer', label: 'What players offer', kind: 'item' }, { id: 'item', label: 'What they get', kind: 'item' }],
    next: 'Give players a hint what to offer, for example in a book or a conversation.',
    build: (id, _name, { offer, item }, { place }) => {
      const only = once(`${id.toLowerCase()}_done`);
      return interaction(id, place, 16, true, [{
        key: 'offer', type: 'drop_item', item: offer, remove: true, conditions: [inside(place, 3), only.condition],
        onComplete: [only.action, sound('block.respawn_anchor.charge'), message('<gold>Your offering is accepted.', '<gold>Dein Opfer wird angenommen.'), wait(2, [{ key: 'item', type: 'give_item', item }, experience('small')])]
      }]);
    }
  },
  {
    id: 'riddle', label: 'Riddle', group: SECRETS, description: 'A stone asks a riddle. Players write the answer in the chat while they stand next to it.', places: [{ ...HERE, block: true }],
    questions: [{ id: 'answerDe', label: 'Answer in German', kind: 'text' }, { id: 'answerEn', label: 'Answer in English', kind: 'text', optional: true }, { id: 'item', label: 'Reward', kind: 'item' }],
    next: 'Write the riddle in both languages.',
    build: (id, _name, { answerDe, answerEn, item }, { place }) => {
      const only = once(`${id.toLowerCase()}_solved`);
      const answers = [...new Set([String(answerDe).trim(), String(answerEn).trim()].filter(Boolean))];
      return interaction(id, place, 16, true, [
        block('ask', place, { conditions: [only.condition], onComplete: [message('<light_purple><italic>Write your riddle here.', '<light_purple><italic>Schreibe hier dein Rätsel.')] }),
        ...answers.map((answer, index) => ({
          key: `answer_${index + 1}`, type: 'chat', message: answer, cancel: true, conditions: [inside(place, 6), only.condition],
          onComplete: [only.action, sound('ui.toast.challenge_complete'), message('<light_purple><italic>Well answered.', '<light_purple><italic>Gut geantwortet.'), { key: 'item', type: 'give_item', item }, experience('small')]
        }))
      ]);
    }
  },
  {
    id: 'hiddenDoor', label: 'Hidden door', group: WAYS, description: 'A switch opens a wall for some seconds. Then it closes again.', places: [SWITCH, DOOR],
    questions: [{ id: 'material', label: 'Block of the door', kind: 'block', value: 'minecraft:stone_bricks' }, { id: 'seconds', label: 'Open for (seconds)', kind: 'number', value: 8 }],
    next: 'Set the switch and the door, if you have not chosen them yet.',
    build: (id, _name, { material, seconds }, places) => interaction(id, places.place, 24, true, [block('switch', places.place, { onComplete: openDoor(places.door, material, seconds) })])
  },
  {
    id: 'lockedDoor', label: 'Locked door', group: WAYS, description: 'Only opens for players who have the key. The key can be used up.', places: [{ ...SWITCH, label: 'Lock' }, DOOR],
    questions: [{ id: 'key', label: 'Key', kind: 'item' }, { id: 'use', label: 'What happens to the key', kind: 'choice', value: 'keep', options: [{ value: 'keep', label: 'Players keep it' }, { value: 'take', label: 'It is used up' }] }, { id: 'material', label: 'Block of the door', kind: 'block', value: 'minecraft:iron_block' }, { id: 'seconds', label: 'Open for (seconds)', kind: 'number', value: 8 }],
    next: 'Set the lock and the door, if you have not chosen them yet.',
    build: (id, _name, { key, use, material, seconds }, places) => interaction(id, places.place, 24, true, [block('lock', places.place, {
      conditions: [{ key: 'key', type: 'inventory_contains', item: key, amount: 1 }],
      onConditionFail: [sound('block.chest.locked'), message('<red>It is locked. Somewhere there must be a key.', '<red>Verschlossen. Irgendwo muss es einen Schlüssel geben.')],
      onComplete: [...(use === 'take' ? [{ key: 'key', type: 'remove_item', item: key }] : []), sound('block.iron_door.open', 'lock'), ...openDoor(places.door, material, seconds)]
    })])
  },
  {
    id: 'passage', label: 'Secret passage', group: WAYS, description: 'Players use a block and come out somewhere else, for example behind a bookshelf.', places: [{ ...HERE, label: 'Entrance', block: true }, { id: 'exit', label: 'Exit' }],
    questions: [{ id: 'level', label: 'From level', kind: 'number', value: 1 }],
    next: 'Set the entrance and the exit, if you have not chosen them yet.',
    build: (id, _name, { level }, places) => interaction(id, places.place, 16, true, [block('enter', places.place, {
      ...(Number(level) > 1 ? { conditions: [{ key: 'level', type: 'character_level', minLevel: level }], onConditionFail: [message(`<red>You are not strong enough yet. Come back at level ${level}.`, `<red>Dafür bist du noch nicht stark genug. Komm mit Level ${level} wieder.`)] } : {}),
      onComplete: [sound('block.wooden_trapdoor.open'), { key: 'through', type: 'teleport', target: at(places.exit) }]
    })])
  },
  {
    id: 'treasure', label: 'Search something', group: TASKS, description: 'Players search a block for some seconds and find something. Once for each character.', places: [{ ...HERE, block: true }],
    questions: [{ id: 'item', label: 'What they find', kind: 'item' }, { id: 'amount', label: 'How many', kind: 'number', value: 1 }, { id: 'seconds', label: 'Takes (seconds)', kind: 'number', value: 4 }],
    build: (id, _name, { item, amount, seconds }, { place }) => interaction(id, place, 16, false, [block('search', place, {
      holdTime: seconds, holdTitle: both('Searching', 'Wird durchsucht'),
      onComplete: [sound('entity.item.pickup'), message('<green>You have found something!', '<green>Du hast etwas gefunden!'), { key: 'item', type: 'give_item', item, amount }]
    })])
  },
  {
    id: 'notice', label: 'Notice board', group: TASKS, description: 'Players use a block and get a quest. Afterwards the board has nothing new for them.', places: [{ ...HERE, block: true }],
    questions: [{ id: 'quest', label: 'Quest', kind: 'quest' }],
    build: (id, _name, { quest }, { place }) => interaction(id, place, 16, true, [block('read', place, {
      guide: true, conditions: [{ key: 'new', type: 'inverted', mode: 'and', conditions: [{ key: 'completed', type: 'completed_quest', quest }, { key: 'active', type: 'active_quest', quest }] }],
      onConditionFail: [message('<gray>There is nothing new for you here.', '<gray>Hier gibt es nichts Neues für dich.')],
      onComplete: [sound('item.book.page_turn'), message('<yellow>A notice catches your eye.', '<yellow>Ein Aushang fällt dir auf.'), { key: 'quest', type: 'start_quest', quest }]
    })])
  },
  {
    id: 'donation', label: 'Donation box', group: TASKS, description: 'Everybody can bring an item again and again and gets some money for it.', places: [{ ...HERE, block: true }],
    questions: [{ id: 'item', label: 'What is needed', kind: 'item' }, { id: 'amount', label: 'How many at once', kind: 'number', value: 5 }, { id: 'pay', label: 'Money for it', kind: 'number', value: 10 }],
    build: (id, _name, { item, amount, pay }, { place }) => interaction(id, place, 16, true, [block('donate', place, {
      guide: true, conditions: [{ key: 'item', type: 'inventory_contains', item, amount }],
      onConditionFail: [message(`<gray>You need ${amount} of them for this.`, `<gray>Dafür brauchst du ${amount} Stück.`)],
      onComplete: [{ key: 'item', type: 'remove_item', item, amount }, sound('entity.villager.yes'), message('<green>Thank you for your help!', '<green>Danke für deine Hilfe!'), money(Number(pay))]
    })])
  }
];
