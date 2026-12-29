import type { ComponentEntry, EntryCategory } from '../api/types';

/** Names for components whose id alone doesn't say enough. Everything else is derived from the id. */
const COMPONENT_LABELS: Record<string, string> = {
  'action:event_participation': 'Give participation',
  'action:message': 'Send a message',
  'action:title': 'Show a title',
  'action:repeat': 'Repeat steps',
  'action:delay': 'Wait, then do steps',
  'action:run_as': 'Do steps for other players',
  'action:score': 'Change a score',
  'action:stage': 'Jump to a stage',
  'action:stop_event': 'End an event',
  'action:scaled_level': 'Give levels (scaled)',
  'action:play_dialogue': 'Start a dialogue',
  'action:spawner': 'Use a spawner',
  'action:spawn_mob': 'Spawn mobs',
  'action:remove_mob': 'Remove mobs',
  'action:walk_mob': 'Make a mob walk',
  'action:give_item': 'Give an item',
  'action:remove_item': 'Take an item',
  'action:give_currency': 'Give currency or XP',
  'action:remove_currency': 'Take currency',
  'action:start_quest': 'Start a quest',
  'action:remove_quest': 'Remove a quest',
  'action:start_event': 'Start an event',
  'action:play_sound': 'Play a sound',
  'action:set_block': 'Change a block',
  'action:place_scenery': 'Show scenery',
  'action:track_location': 'Show the way to a place',
  'action:run_command': 'Run a command (server)',
  'action:command': 'Run a command',
  'action:show_ibc': 'Show blocks to a player',
  'action:hide_ibc': 'Hide blocks from a player',
  'action:reset_ibc': 'Reset the blocks of a player',
  'objective:kill_mob': 'Kill mobs',
  'objective:kill_player': 'Kill players',
  'objective:interact_mob': 'Talk to an NPC',
  'objective:deliver_item': 'Deliver items to an NPC',
  'objective:block_interact': 'Use a block',
  'objective:use_prop': 'Use shown scenery',
  'objective:escort_mob': 'Escort a mob',
  'objective:entity_interact': 'Use an entity',
  'objective:location': 'Reach a place',
  'objective:enter_region': 'Enter a region',
  'objective:wait': 'Wait for a time',
  'objective:timer': 'Time limit',
  'objective:timed_defense': 'Defend for a time',
  'objective:job_craft_item': 'Craft a job item',
  'objective:break_block': 'Break blocks',
  'objective:place_item': 'Place a block',
  'objective:catch_fish': 'Catch fish',
  'objective:pickup_item': 'Pick up items',
  'objective:drop_item': 'Drop an item',
  'objective:consume_item': 'Eat or drink something',
  'objective:use_item': 'Use an item',
  'objective:complete_event': 'Complete an event',
  'objective:complete_quest': 'Complete a quest',
  'objective:impossible': 'Never done by itself',
  'objective:instant': 'Done at once',
  'condition:region_threat': 'Threat of the region',
  'condition:region_standing': 'Standing of the alliance in the region',
  'condition:event_score': 'Score of this event',
  'condition:global_score': 'Score of the whole server',
  'condition:player_score': 'Score of the player',
  'condition:inverted': 'None of these',
  'condition:event_state': 'State of an event',
  'condition:event_range': 'Player is in range of an event',
  'condition:players_in_range': 'Number of players nearby',
  'condition:stage': 'Stage of a quest',
  'condition:location': 'Near a place',
  'condition:minecraft_time': 'Time of day in the world',
  'condition:time': 'Real time of day',
  'condition:inventory_contains': 'Has an item'
};

/** The components authors reach for most, in the order they are offered. */
export const COMMON_COMPONENTS: Record<EntryCategory, string[]> = {
  action: ['message', 'spawn_mob', 'event_participation', 'give_item', 'give_currency', 'score', 'stop_event', 'remove_mob', 'repeat', 'delay', 'run_as', 'play_dialogue', 'start_quest', 'play_sound'],
  objective: ['kill_mob', 'interact_mob', 'block_interact', 'location', 'deliver_item', 'wait', 'timer', 'timed_defense', 'break_block'],
  condition: ['event_score', 'player_score', 'character_level', 'completed_quest', 'active_quest', 'event_state', 'players_in_range', 'alliance', 'inverted']
};

/** Components that exist but do nothing useful yet. Files that use them still show them. */
const HIDDEN_COMPONENTS = new Set(['display_marker', 'dummy']);

/** Only makes sense inside of an event. */
const EVENT_COMPONENTS = new Set(['event_participation', 'event_score', 'timed_defense']);

export function componentChoices(entries: ComponentEntry[], category: EntryCategory, docType: string) {
  const common = COMMON_COMPONENTS[category];
  const rank = (id: string) => common.includes(id) ? common.indexOf(id) : common.length;
  return entries
    .filter((entry) => !HIDDEN_COMPONENTS.has(entry.id) && (!entry.contexts?.length || entry.contexts.includes(docType)))
    .map((entry) => ({ id: entry.id, label: componentLabel(category, entry.id), description: entry.description, common: common.includes(entry.id) && (docType === 'events' || !EVENT_COMPONENTS.has(entry.id)) }))
    .sort((left, right) => Number(right.common) - Number(left.common) || (left.common ? rank(left.id) - rank(right.id) : left.label.localeCompare(right.label)));
}

const PARAM_LABELS: Record<string, string> = {
  mob: 'Mob', mobs: 'Mobs', goal: 'How many', amount: 'Amount', chance: 'Chance in %', display: 'Text for players', displayText: 'Text for players',
  hidden: 'Hidden from players', optional: 'Optional', highlight: 'More NPCs to highlight', persistent: 'Keeps counting after it is done', global: 'Counts for the whole server', cancel: 'Cancel the original action',
  scopeProgress: 'Who the progress steps run for', scopeComplete: 'Who the completion steps run for', scopeSuccess: 'Who the success steps run for',
  scopeFail: 'Who the failure steps run for', scopeConditionFail: 'Who the steps for unmet conditions run for',
  holdTime: 'Hold for (seconds)', holdTitle: 'Text while holding', homeRange: 'Distance mobs keep to their spawn', randomxz: 'Spread sideways', randomy: 'Spread up and down',
  scale: 'Grow with the number of players', x: 'X', y: 'Y', z: 'Z', id: 'ID', guide: 'Show the way there', rotation: 'Rotation (degrees)', animated: 'Play the animation of the model',
  startLocation: 'Location', range: 'Range', canActivateRange: 'Start range', displayName: 'Name', giveAllRewards: 'Give all reached reward tiers',
  autoStart: 'Starts by itself', autoNext: 'Continue by itself', npcId: 'NPC', canStartFromNPC: 'Starts when talking to the NPC', participationProfile: 'Participation rules',
  timeoutSeconds: 'Time limit', startMessage: 'Message at the start', completeMessage: 'Message at the end', description: 'Description',
  destination: 'Goes to', helper: 'Mob it calls', captiveOf: 'Held captive by', traits: 'Traits', health: 'Health', damage: 'Damage', speed: 'Speed',
  rawDelay: 'Duration', mode: 'Mode', repetitions: 'Times', delay: 'Time between', failed: 'Counts as failed'
};

const SLOT_LABELS: Record<string, string> = {
  conditions: 'Only if', startConditions: 'Can start if', objectives: 'Goals', actions: 'Steps', runAfter: 'Then', onStart: 'At the start', onFinish: 'When it is done',
  onUpdate: 'While it runs', onProgress: 'Each time', onComplete: 'When done', onFail: 'If it fails', onConditionFail: 'If a condition is not met',
  onExpire: 'When the time is up', onSuccess: 'If true'
};

export function componentLabel(category: EntryCategory, type: string) {
  return COMPONENT_LABELS[`${category}:${type}`] ?? humanize(type);
}

export function paramLabel(name: string) {
  return PARAM_LABELS[name] ?? humanize(name);
}

export function slotLabel(name: string, owner?: EntryCategory) {
  if (owner === 'condition' && name === 'onFail') return 'If not';
  const last = name.split('.').at(-1)!;
  return SLOT_LABELS[last] ?? humanize(last);
}

/** Turns `kill_mob`, `holdTime` and `erethon:copper_ingot` into words. */
export function humanize(id: string) {
  const words = id.replace(/^[a-z0-9_.-]+:/, '').replace(/([a-z\d])([A-Z])/g, '$1 $2').replace(/[_.-]+/g, ' ').trim().toLowerCase();
  return words.charAt(0).toUpperCase() + words.slice(1);
}
