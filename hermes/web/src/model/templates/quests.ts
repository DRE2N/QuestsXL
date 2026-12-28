import { ADVANCED, at, both, experience, message, money, sound, stage, yaml, type Template } from './shared';

const quest = (name: string, description: [string, string], content: Record<string, unknown>) => yaml({ displayName: both(name, name), description: both(...description), ...content });
const talk = (key: string, mob: unknown, display: [string, string], onComplete: object[] = []) => ({ key, type: 'interact_mob', mob, display: both(...display), ...(onComplete.length > 0 ? { onComplete } : {}) });
const dialogueStep = (dialogue: unknown) => dialogue ? [{ key: 'dialogue', type: 'play_dialogue', dialogue }] : [];

export const QUESTS: Template[] = [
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
    build: (_id, name, { enemy, amount }) => yaml({
      displayName: both(`[Daily] ${name}`, `[Täglich] ${name}`), description: both('Defeat the enemies.', 'Besiege die Feinde.'),
      stages: [{
        id: 0,
        objectives: [{ key: 'defeat', type: 'kill_mob', display: both('Enemies defeated', 'Feinde besiegt'), mobs: [enemy], goal: amount }],
        onFinish: [message('<green>Daily quest completed!', '<green>Tägliche Quest abgeschlossen!'), money(20), experience('small')]
      }]
    })
  },
  {
    id: 'investigation', label: 'Investigation', group: ADVANCED, description: 'Players look at three places in any order and report what they found.',
    questions: [{ id: 'npc', label: 'Who gives the task', kind: 'mob' }, { id: 'dialogue', label: 'Conversation at the end', kind: 'dialogue', optional: true }],
    places: [{ id: 'first', label: 'First clue', block: true }, { id: 'second', label: 'Second clue', block: true }, { id: 'third', label: 'Third clue', block: true }],
    next: 'Write what the clues tell.',
    build: (_id, name, { npc, dialogue }, places) => {
      const clue = (key: string, en: string, de: string, text: [string, string]) => ({
        key, type: 'block_interact', location: at(places[key]), holdTime: 3, holdTitle: both('Searching', 'Wird untersucht'), display: both(en, de),
        onComplete: [message(`<gray><italic>${text[0]}`, `<gray><italic>${text[1]}`), sound('item.book.page_turn')]
      });
      return quest(name, ['Find out what happened.', 'Finde heraus, was passiert ist.'], {
        stages: [
          { id: 0, objectives: [clue('first', 'Examine the first place', 'Untersuche den ersten Ort', ['Somebody was here not long ago.', 'Vor Kurzem war jemand hier.']), clue('second', 'Examine the second place', 'Untersuche den zweiten Ort', ['These traces do not fit.', 'Diese Spuren passen nicht zusammen.']), clue('third', 'Examine the third place', 'Untersuche den dritten Ort', ['Now it makes sense.', 'Jetzt ergibt es einen Sinn.'])] },
          { id: 1, objectives: [talk('report', npc, ['Report what you found', 'Berichte, was du gefunden hast'], dialogueStep(dialogue))], onFinish: [message('<green>I would never have guessed. Thank you!', '<green>Darauf wäre ich nie gekommen. Danke!'), money(60), experience('side_quest')] }
        ]
      });
    }
  },
  {
    id: 'choice', label: 'Choose a side', group: ADVANCED, description: 'Two people want the same item. Players decide who gets it, and other content can react to it.',
    questions: [{ id: 'npc', label: 'Who gives the task', kind: 'mob' }, { id: 'item', label: 'What both want', kind: 'item' }, { id: 'first', label: 'First person', kind: 'mob' }, { id: 'second', label: 'Second person', kind: 'mob' }],
    next: 'Other content can check the decision with the condition “Player score”. The scores are in the second stage.',
    build: (id, name, { npc, item, first, second }) => {
      const give = (key: string, mob: unknown, display: [string, string], text: [string, string], reward: object) => ({
        key, type: 'deliver_item', optional: true, mob, item, amount: 1, display: both(...display),
        onComplete: [message(`<green>${text[0]}`, `<green>${text[1]}`), { key: 'decision', type: 'score', score: `${id.toLowerCase()}_${key}` }, reward, stage(2)]
      });
      return quest(name, ['Two people want the same thing. Whom do you help?', 'Zwei Leute wollen dasselbe. Wem hilfst du?'], {
        stages: [
          { id: 0, objectives: [talk('start', npc, ['Ask what this is about', 'Frage, worum es geht'], [{ key: 'item', type: 'give_item', item }])], onFinish: [message('<yellow>Take this. Both want it, and you decide who gets it.', '<yellow>Nimm das. Beide wollen es, und du entscheidest, wer es bekommt.')] },
          {
            id: 1,
            objectives: [
              { key: 'decide', type: 'impossible', display: both('Decide who gets it', 'Entscheide, wer es bekommt') },
              give('first', first, ['Give it to the first person', 'Gib es der ersten Person'], ['A good choice. Here is your share.', 'Eine gute Wahl. Hier ist dein Anteil.'], money(80)),
              give('second', second, ['Give it to the second person', 'Gib es der zweiten Person'], ['I have no money, but I can teach you something.', 'Geld habe ich keines, aber ich kann dir etwas beibringen.'], experience('side_quest'))
            ]
          },
          { id: 2, objectives: [talk('report', npc, ['Tell how you decided', 'Erzähle, wie du dich entschieden hast'])], onFinish: [message('<green>So that is your choice. I will remember it.', '<green>So hast du dich also entschieden. Das merke ich mir.'), experience('side_quest')] }
        ]
      });
    }
  },
  {
    id: 'hunt', label: 'Hunt a leader', group: ADVANCED, description: 'Players weaken a group, find its camp, defeat the leader and bring proof.',
    questions: [{ id: 'npc', label: 'Who gives the task', kind: 'mob' }, { id: 'enemy', label: 'Enemies', kind: 'mob' }, { id: 'amount', label: 'How many', kind: 'number', value: 8 }, { id: 'leader', label: 'Leader', kind: 'mob' }],
    places: [{ id: 'camp', label: 'Camp' }],
    next: 'The leader has to live in the camp. Set that under Mobs and Monster Camps.',
    build: (_id, name, { npc, enemy, amount, leader }, { camp }) => quest(name, ['A group makes this area unsafe. End it.', 'Eine Gruppe macht die Gegend unsicher. Beende das.'], {
      stages: [
        { id: 0, objectives: [{ key: 'weaken', type: 'kill_mob', display: both('Enemies defeated', 'Feinde besiegt'), mobs: [enemy], goal: amount }], onFinish: [message('<yellow>That was only a part of them. Find their camp.', '<yellow>Das war nur ein Teil von ihnen. Finde ihr Lager.')] },
        { id: 1, objectives: [{ key: 'camp', type: 'location', location: at(camp), range: 12, display: both('Find the camp', 'Finde das Lager') }], onFinish: [message('<yellow>There is the leader!', '<yellow>Da ist der Anführer!'), sound('entity.wither.ambient')] },
        { id: 2, objectives: [{ key: 'leader', type: 'kill_mob', display: both('Defeat the leader', 'Besiege den Anführer'), mobs: [leader], goal: 1 }] },
        { id: 3, objectives: [talk('report', npc, ['Return with the good news', 'Kehre mit der guten Nachricht zurück'])], onFinish: [message('<green>Now we can sleep again. Thank you!', '<green>Jetzt können wir wieder ruhig schlafen. Danke!'), money(120), experience('story_quest')] }
      ]
    })
  },
  {
    id: 'courier', label: 'Deliver in time', group: ADVANCED, description: 'Players get something and have to bring it to somebody quickly. If they are late, they start again.',
    questions: [{ id: 'sender', label: 'Who gives it', kind: 'mob' }, { id: 'receiver', label: 'Who gets it', kind: 'mob' }, { id: 'item', label: 'Item', kind: 'item' }, { id: 'minutes', label: 'Time in minutes', kind: 'number', value: 5 }],
    next: 'Walk the way once yourself to see whether the time is enough.',
    build: (_id, name, { sender, receiver, item, minutes }) => quest(name, ['This has to arrive quickly.', 'Das muss schnell ankommen.'], {
      stages: [
        { id: 0, objectives: [talk('fetch', sender, ['Fetch the delivery', 'Hole die Lieferung ab'], [{ key: 'item', type: 'give_item', item }])], onFinish: [message('<yellow>Hurry, it must not be late!', '<yellow>Beeil dich, es darf nicht zu spät kommen!')] },
        {
          id: 1,
          objectives: [
            { key: 'deliver', type: 'deliver_item', display: both('Bring the delivery in time', 'Bringe die Lieferung rechtzeitig'), mob: receiver, item, amount: 1 },
            { key: 'time', type: 'timer', time: Number(minutes) * 60, onExpire: [message('<red>Too late. Fetch a new delivery.', '<red>Zu spät. Hole eine neue Lieferung ab.'), { key: 'take_back', type: 'remove_item', item }, stage(0)] }
          ],
          onFinish: [message('<green>That was quick!', '<green>Das ging schnell!'), money(70), experience('side_quest')]
        }
      ]
    })
  },
  {
    id: 'order', label: 'Have something made', group: ADVANCED, description: 'Players bring two kinds of material, wait until the work is done and get the finished item.',
    questions: [{ id: 'npc', label: 'Who makes it', kind: 'mob' }, { id: 'result', label: 'Finished item', kind: 'item' }, { id: 'first', label: 'First material', kind: 'item' }, { id: 'firstAmount', label: 'How many', kind: 'number', value: 5 }, { id: 'second', label: 'Second material', kind: 'item' }, { id: 'secondAmount', label: 'How many', kind: 'number', value: 3 }, { id: 'minutes', label: 'Work takes (minutes)', kind: 'number', value: 3 }],
    build: (_id, name, { npc, result, first, firstAmount, second, secondAmount, minutes }) => quest(name, ['With the right material I can make you something.', 'Mit dem richtigen Material kann ich dir etwas herstellen.'], {
      stages: [
        { id: 0, objectives: [{ key: 'first', type: 'deliver_item', display: both('Bring the first material', 'Bringe das erste Material'), mob: npc, item: first, amount: firstAmount }, { key: 'second', type: 'deliver_item', display: both('Bring the second material', 'Bringe das zweite Material'), mob: npc, item: second, amount: secondAmount }], onFinish: [message('<yellow>That will do. Come back in a while.', '<yellow>Das passt. Komm in einer Weile wieder.'), sound('block.anvil.use')] },
        { id: 1, objectives: [{ key: 'work', type: 'wait', duration: Number(minutes) * 60, display: both('Wait until it is finished', 'Warte, bis es fertig ist') }], onFinish: [message('<yellow>Your order is ready.', '<yellow>Deine Bestellung ist fertig.')] },
        { id: 2, objectives: [talk('fetch', npc, ['Fetch your order', 'Hole deine Bestellung ab'])], onFinish: [message('<green>Here it is. Good work, if I may say so.', '<green>Da ist es. Gute Arbeit, wenn ich das sagen darf.'), { key: 'item', type: 'give_item', item: result }, experience('side_quest')] }
      ]
    })
  },
  {
    id: 'followup', label: 'Next part of a story', group: ADVANCED, description: 'Only starts after another quest and from a certain level: talk, travel, fight and return.',
    questions: [{ id: 'before', label: 'Quest before this one', kind: 'quest' }, { id: 'level', label: 'From level', kind: 'number', value: 5 }, { id: 'npc', label: 'Who tells the story', kind: 'mob' }, { id: 'dialogue', label: 'Conversation at the start', kind: 'dialogue', optional: true }, { id: 'enemy', label: 'Enemies at the place', kind: 'mob' }, { id: 'amount', label: 'How many', kind: 'number', value: 5 }],
    places: [{ id: 'target', label: 'Where they travel' }],
    build: (_id, name, { before, level, npc, dialogue, enemy, amount }, { target }) => quest(name, ['The story goes on.', 'Die Geschichte geht weiter.'], {
      conditions: [{ key: 'story', type: 'completed_quest', quest: before }, { key: 'level', type: 'character_level', minLevel: level }],
      stages: [
        { id: 0, objectives: [talk('talk', npc, ['Hear what happened', 'Höre, was passiert ist'], dialogueStep(dialogue))] },
        { id: 1, onStart: [{ key: 'way', type: 'track_location', name: both('Destination', 'Ziel'), location: at(target) }], objectives: [{ key: 'travel', type: 'location', location: at(target), range: 10, display: both('Travel to the place', 'Reise zu dem Ort') }], onFinish: [message('<red>You are not alone here.', '<red>Du bist hier nicht allein.')] },
        { id: 2, objectives: [{ key: 'fight', type: 'kill_mob', display: both('Enemies defeated', 'Feinde besiegt'), mobs: [enemy], goal: amount }] },
        { id: 3, objectives: [talk('report', npc, ['Return and report', 'Kehre zurück und berichte'])], onFinish: [message('<green>Then it is true. We will need you again.', '<green>Dann ist es also wahr. Wir werden dich wieder brauchen.'), money(100), experience('story_quest')] }
      ]
    })
  },
  {
    id: 'tour', label: 'Journey to three places', group: ADVANCED, description: 'Players visit three places one after another and learn something at each of them.',
    questions: [], places: [{ id: 'first', label: 'First place' }, { id: 'second', label: 'Second place' }, { id: 'third', label: 'Third place' }],
    next: 'Write what players learn at each place.',
    build: (_id, name, _answers, places) => {
      const visit = (id: number, key: string, en: string, de: string, story: [string, string], rewards: object[] = []) => ({
        id, onStart: [{ key: 'way', type: 'track_location', name: both(en, de), location: at(places[key]) }],
        objectives: [{ key: 'visit', type: 'location', location: at(places[key]), range: 8, display: both(`Travel to: ${en}`, `Reise zu: ${de}`) }],
        onFinish: [message(`<gray><italic>${story[0]}`, `<gray><italic>${story[1]}`), sound('block.amethyst_block.chime'), ...rewards]
      });
      return quest(name, ['Travel through the land and get to know it.', 'Reise durch das Land und lerne es kennen.'], {
        stages: [visit(0, 'first', 'First place', 'Erster Ort', ['This is where it began.', 'Hier hat alles begonnen.']), visit(1, 'second', 'Second place', 'Zweiter Ort', ['Many have passed through here.', 'Viele sind hier vorbeigekommen.']), visit(2, 'third', 'Third place', 'Dritter Ort', ['And this is where the journey ends.', 'Und hier endet die Reise.'], [money(50), experience('side_quest')])]
      });
    }
  },
  {
    id: 'weekly', label: 'Weekly quest', group: ADVANCED, description: 'Players take part in a number of events, no matter which ones.',
    questions: [{ id: 'amount', label: 'How many events', kind: 'number', value: 5 }],
    next: 'Add it to the weekly quests under Periodic quests, so that players can get it.',
    build: (_id, name, { amount }) => yaml({
      displayName: both(`[Weekly] ${name}`, `[Wöchentlich] ${name}`), description: both('Help with events in the world.', 'Hilf bei Ereignissen in der Welt.'),
      stages: [{ id: 0, objectives: [{ key: 'events', type: 'complete_event', select: 'world_events', display: both('Events completed', 'Ereignisse abgeschlossen'), goal: amount }], onFinish: [message('<green>Weekly quest completed!', '<green>Wöchentliche Quest abgeschlossen!'), money(150), experience('story_quest')] }]
    })
  }
];
