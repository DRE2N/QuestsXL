import type { AssetCatalog, AssetOption, QxlDocument, QxlEntry } from '../api/types';
import { filledWords } from './filled';
import { componentLabel, humanize } from './labels';

/** A sentence in pieces. The strong parts are names and numbers from the content. */
export type Phrase = Array<string | { strong: string }>;
export type StepText = { title: Phrase; detail?: string };

export type Names = {
  mob: (id: unknown) => string;
  item: (id: unknown) => string;
  /** The event or quest that is being edited, so that references to itself read naturally. */
  self: string;
};

export function createNames(assets: AssetCatalog, self: string): Names {
  const index = (options: AssetOption[] = []) => new Map(options.map((option) => [option.id.toLowerCase(), option]));
  const mobs = index(assets.mobs);
  const items = index(assets.items);
  const named = (options: Map<string, AssetOption>) => (id: unknown) => {
    const key = String(id ?? '').trim();
    if (!key) return '?';
    if (key.includes('%') || key.includes('{{')) return filledWords(key);
    const displayName = plainText(options.get(key.toLowerCase())?.displayName);
    return displayName || humanize(key);
  };
  return { mob: named(mobs), item: named(items), self };
}

export function phraseText(phrase: Phrase) {
  return phrase.map((part) => typeof part === 'string' ? part : part.strong).join('');
}

/** The text of one language, undefined if it is not translated. Text without languages is the same in all of them. */
export function textIn(value: unknown, language: 'en' | 'de'): string | undefined {
  if (value == null) return undefined;
  if (typeof value === 'object') return textIn((value as Record<string, unknown>)[language], language);
  const text = String(value);
  if (!/(?:^|;)\s*(en|de)=/.test(text)) return text;
  return new RegExp(`(?:^|;)\\s*${language}=([\\s\\S]*?)(?=;\\s*(?:en|de)=|$)`).exec(text)?.[1];
}

/** The English text, or the German one if there is no other, without formatting tags. */
const EVENT_KINDS: Record<string, string> = { world_events: 'any public event', fixed_events: 'any event at a fixed place', incidents: 'any incident' };

export function plainText(value: unknown): string {
  return withoutTags(filledWords(textIn(value, 'en') ?? textIn(value, 'de') ?? ''));
}

export function withoutTags(text: string) {
  return text.replace(/<\/?[#!a-zA-Z][^<>]*>/g, '').replace(/\s+/g, ' ').replace(/;\s*$/, '').trim();
}

function s(strings: TemplateStringsArray, ...values: unknown[]): Phrase {
  return strings.flatMap((text, index) => [text, ...(index < values.length ? [{ strong: String(values[index]) }] : [])]).filter((part) => part !== '');
}

function join(...phrases: Array<Phrase | string | false | undefined>): Phrase {
  return phrases.flatMap((phrase) => !phrase ? [] : typeof phrase === 'string' ? [phrase] : phrase);
}

function listed(ids: unknown, name: (id: unknown) => string, last = 'or') {
  const all = (Array.isArray(ids) ? ids : String(ids ?? '').split(',')).map((id) => String(id).trim()).filter(Boolean);
  const names = Array.from(new Set(all.map(name)));
  if (names.length === 0) return '?';
  if (names.length > 3) return `${names.slice(0, 2).join(', ')} ${last} ${names.length - 2} more`;
  return names.length === 1 ? names[0] : `${names.slice(0, -1).join(', ')} ${last} ${names.at(-1)}`;
}

export function place(value: unknown): string {
  if (value == null || value === '') return '';
  if (typeof value === 'string') return value;
  const { incidentSite, ref, x, y, z } = value as Record<string, unknown>;
  if (incidentSite) return humanize(String(incidentSite));
  if (ref) return humanize(String(ref).split('.').at(-1)!);
  return [x, y, z].every((part) => part == null) ? '' : [x, y, z].map((part) => part ?? 0).join(', ');
}

export function duration(value: unknown, ticks = false): string {
  const number = Number(value);
  if (value == null || value === '') return '0 s';
  if (Number.isNaN(number)) return String(value);
  const seconds = ticks ? number / 20 : number;
  if (seconds >= 3600 && seconds % 3600 === 0) return `${seconds / 3600} h`;
  if (seconds >= 60 && seconds % 60 === 0) return `${seconds / 60} min`;
  return seconds > 90 ? `${Math.floor(seconds / 60)} min ${Math.round(seconds % 60)} s` : `${Math.round(seconds * 100) / 100} s`;
}

const RUN_AS: Record<string, string> = { event_in_range: 'every player at the event', event_participants: 'every participant', online: 'every online player' };

const COMPARISONS: Record<string, string> = { at_least: 'is at least', at_most: 'is at most', exactly: 'is exactly' };

function scoreCheck(kind: string, params: Record<string, unknown>): Phrase {
  const mode = String(params.mode ?? 'at_least').toLowerCase();
  if (mode === 'unset') return join(`${kind} score `, s`${params.score ?? '?'}`, ' is still 0');
  return join(`${kind} score `, s`${params.score ?? '?'} ${COMPARISONS[mode] ?? mode} ${params.value ?? 1}`);
}

function describeAction(entry: QxlEntry, names: Names): StepText | undefined {
  const p = entry.params;
  const count = p.amount ?? 1;
  const own = (id: unknown) => !id || String(id).toLowerCase() === names.self.toLowerCase();
  switch (entry.type) {
    case 'message': return { title: s`Tell ${`“${shorten(plainText(p.message))}”`}` };
    case 'title': return { title: s`Show the title ${`“${shorten(plainText(p.title) || plainText(p.subtitle))}”`}` };
    case 'spawn_mob': {
      const scale = String(p.scale ?? 'none').toLowerCase();
      return {
        title: s`Spawn ${count} × ${listed(p.mob ?? p.mobs, names.mob)}`,
        detail: details(p.level != null && `level ${p.level}`, place(p.location) && `at ${place(p.location)}`, ['amount', 'both'].includes(scale) && 'more with more players', ['health', 'both'].includes(scale) && 'stronger with more players')
      };
    }
    case 'remove_mob': return { title: s`Remove every ${listed(p.mobs, names.mob, 'and')}`, detail: details((p.range ?? p.radius) != null && `within ${p.range ?? p.radius} blocks`) };
    case 'show_mob': return { title: s`Show ${listed(p.mobs ?? p.mob, names.mob, 'and')}` };
    case 'hide_mob': return { title: s`Hide ${listed(p.mobs ?? p.mob, names.mob, 'and')}` };
    case 'give_item': return { title: s`Give ${count} × ${names.item(p.item)}`, detail: details(p.level != null && p.level !== '' && `level ${p.level}`, p.chance != null && Number(p.chance) < 100 && `${p.chance} % chance`) };
    case 'remove_item': return { title: s`Take ${count} × ${names.item(p.item)}` };
    case 'give_experience': return { title: s`Give experience for a ${humanize(String(p.size ?? 'side_quest')).toLowerCase()}`, detail: details(p.level != null && Number(p.level) > 0 && `level ${p.level}`) };
    case 'give_currency':
    case 'remove_currency': {
      const currency = String(p.currency || 'herone');
      const verb = entry.type === 'give_currency' ? 'Give ' : 'Take ';
      return { title: join(verb, currency === 'xp_character' ? s`${count} XP` : s`${count} ${humanize(currency.replace(/^xp_/, ''))}${currency.startsWith('xp_') ? ' XP' : ''}`) };
    }
    case 'scaled_level': return { title: s`Give ${p.level ?? 1} levels, scaled` };
    case 'event_participation': return { title: join(s`Give ${count} participation`, !own(p.id) && s` in ${humanize(String(p.id))}`) };
    case 'score': {
      const operation = String(p.operation ?? 'add').toLowerCase();
      const kind = String(p.scope ?? 'player').toLowerCase();
      const value = p.value ?? 1;
      const score = join(`the ${kind} score `, s`${p.score ?? '?'}`);
      if (operation === 'reset') return { title: join('Reset ', score) };
      if (operation === 'set') return { title: join('Set ', score, s` to ${value}`) };
      return { title: join(operation === 'remove' ? s`Take ${value} from ` : s`Add ${value} to `, score) };
    }
    case 'repeat': return { title: s`${p.repetitions ?? 1} times${Number(p.delay ?? 0) > 0 ? `, every ${duration(p.delay, true)}` : ''}` };
    case 'delay': return { title: s`After ${duration(p.duration)}` };
    case 'run_as': return { title: s`For ${RUN_AS[String(p.mode ?? 'online').toLowerCase()] ?? humanize(String(p.mode ?? '?')).toLowerCase()}`, detail: details(Number(p.value ?? 0) > 0 && (String(p.mode).toLowerCase() === 'event_participants' ? `with at least ${p.value} participation` : `and up to ${p.value} blocks outside of it`)) };
    case 'stop_event': {
      const failed = String(p.failed) === 'true';
      if (own(p.event)) return { title: failed ? s`The event ${'fails'}` : s`The event ${'ends successfully'}` };
      return { title: s`End ${humanize(String(p.event))}${failed ? ' as failed' : ''}` };
    }
    case 'start_event': return { title: s`Start the event ${humanize(String(p.event ?? '?'))}` };
    case 'stage': return { title: join(s`Go to stage ${p.stage ?? '?'}`, !own(p.id) && s` of ${humanize(String(p.id))}`) };
    case 'start_quest': return { title: s`Start the quest ${humanize(String(p.quest ?? p.id ?? '?'))}` };
    case 'remove_quest': return { title: s`Remove the quest ${humanize(String(p.quest ?? p.id ?? '?'))}` };
    case 'set_tracked_quest': return { title: s`Track the quest ${humanize(String(p.quest ?? '?'))}` };
    case 'play_dialogue': return { title: s`Start the dialogue ${humanize(String(p.dialogue ?? '?'))}` };
    case 'play_sound': return { title: s`Play the sound ${String(p.sound ?? '?').replace(/^minecraft:/, '')}` };
    case 'play_cutscene': return { title: s`Play the cutscene ${p.cutscene ?? '?'}` };
    case 'teleport': return { title: s`Teleport to ${place(p.target ?? p.location) || '?'}` };
    case 'track_location': return { title: s`Show the way to ${plainText(p.name) || place(p.location) || '?'}` };
    case 'place_scenery': return { title: s`Show ${humanize(String(p.scenery ?? '?')).toLowerCase()}${place(p.location) ? ` at ${place(p.location)}` : ''}` };
    case 'set_block': return { title: s`Change the block at ${place(p.location) || '?'} to ${names.item(p.material)}` };
    case 'enter_instance': return { title: s`Show the version ${humanize(String(p.template ?? '?'))} of this place` };
    case 'exit_instance': return { title: ['Show the normal version of this place'] };
    case 'rescue_resident': return { title: s`Unlock the resident ${humanize(String(p.resident ?? '?'))}` };
    case 'open_repair': return { title: ['Open the repair window'] };
    case 'open_shop': return { title: s`Open the shop ${humanize(String(p.shop ?? p.id ?? '?'))}` };
    default: return undefined;
  }
}

function describeObjective(entry: QxlEntry, names: Names): StepText | undefined {
  const p = entry.params;
  const goal = p.goal ?? p.amount ?? 1;
  const watched = isWatcher(entry);
  switch (entry.type) {
    case 'kill_mob': {
      const mobs = listed(p.mobs ?? p.mob, names.mob);
      return watched ? { title: s`Whenever ${mobs} dies` } : { title: s`Kill ${goal} × ${mobs}`, detail: details(String(p.ambient) === 'true' && 'also mobs that live there') };
    }
    case 'interact_mob': return { title: s`Talk to ${listed(p.mob ?? p.mobs, names.mob)}` };
    case 'deliver_item': return { title: s`Bring ${goal} × ${names.item(p.item)} to ${listed(p.mob ?? p.mobs, names.mob)}` };
    case 'block_interact': return { title: s`Use the block at ${place(p.location) || '?'}`, detail: details(Number(p.holdTime ?? 0) > 0 && `hold for ${duration(p.holdTime)}`) };
    case 'use_prop': return { title: s`Use ${p.scenery ? humanize(String(p.scenery)).toLowerCase() : names.item(p.block)}${place(p.location) ? ` at ${place(p.location)}` : ''}`, detail: details(Number(p.holdTime ?? 0) > 0 && `hold for ${duration(p.holdTime)}`) };
    case 'escort_mob': return { title: s`Escort ${names.mob(p.mob)} to ${place(p.destination) || '?'}` };
    case 'break_block': return { title: s`Break ${goal} × ${listed(p.block ?? p.blocks, names.item)}` };
    case 'location': return { title: s`Reach ${place(p.location) || '?'}`, detail: details(p.range != null && `within ${p.range} blocks`) };
    case 'enter_region': return { title: s`Enter ${humanize(String(p.region ?? '?'))}` };
    case 'wait': return { title: s`Wait ${duration(p.duration)}`, detail: details(place(p.location) && `at ${place(p.location)}`) };
    case 'timer': return { title: s`Time limit of ${duration(p.time ?? 60)}` };
    case 'timed_defense': return { title: s`Defend for ${duration(p.duration ?? p.time)}` };
    case 'job_craft_item': return { title: s`Craft ${goal} × ${names.item(p.item)}` };
    case 'drop_item': return { title: s`Drop ${goal} × ${names.item(p.item)}` };
    case 'catch_fish': return { title: s`Catch ${goal} × ${p.item && String(p.item) ? listed(p.item, names.item) : 'any fish'}` };
    case 'pickup_item': return { title: s`Pick up ${goal} × ${listed(p.item, names.item)}` };
    case 'consume_item': return { title: s`Eat or drink ${goal} × ${listed(p.item, names.item)}` };
    case 'use_item': return { title: s`Use ${listed(p.item, names.item)}` };
    case 'complete_event': if (p.select) return { title: s`Complete ${goal} × ${EVENT_KINDS[String(p.select).toLowerCase()] ?? 'any event'}` };
      return { title: s`Complete ${goal} × ${listed(p.events ?? p.event ?? 'any event', (id) => humanize(String(id)))}` };
    case 'complete_quest': return { title: s`Complete the quest ${humanize(String(p.quest ?? p.id ?? '?'))}` };
    default: return undefined;
  }
}

function describeCondition(entry: QxlEntry, names: Names): StepText | undefined {
  const p = entry.params;
  switch (entry.type) {
    case 'event_score': return { title: scoreCheck('Event', p) };
    case 'global_score': return { title: scoreCheck('Server', p) };
    case 'player_score': return { title: scoreCheck('Player', p) };
    case 'job': return { title: s`Job is ${humanize(String(p.job ?? '?'))}` };
    case 'alliance': return { title: String(p.any) === 'true' ? ['Belongs to any alliance'] : s`Belongs to alliance ${p.alliance ?? '?'}` };
    case 'event_state': return { title: s`Event ${humanize(String(p.event ?? p.id ?? '?'))} is ${String(p.state ?? '?').toLowerCase()}` };
    case 'active_quest': return { title: s`Has the quest ${humanize(String(p.quest ?? p.id ?? '?'))}` };
    case 'completed_quest': return { title: s`Has completed the quest ${humanize(String(p.quest ?? p.id ?? '?'))}` };
    case 'stage': return { title: s`Quest ${humanize(String(p.quest ?? p.id ?? '?'))} is at stage ${p.stage ?? '?'}` };
    case 'location': return { title: s`Within ${p.range ?? 1} blocks of ${place(p.location ?? p) || '?'}` };
    case 'players_in_range': return { title: s`${p.min_players ?? 0} to ${p.max_players ?? 0} players ${String(p.mode).toLowerCase() === 'participating' ? 'take part' : 'are nearby'}` };
    case 'time': return { title: s`Between ${clock(p.minHour, p.minMinute)} and ${clock(p.maxHour, p.maxMinute)}` };
    case 'region_threat': return { title: s`Region is ${String(p.min ?? 'calm')} to ${String(p.max ?? 'occupied')}` };
    case 'region_standing': return { title: s`Alliance is at least ${String(p.min ?? '?')} in the region` };
    case 'inverted': return { title: ['None of these is true'] };
    case 'inventory_contains': return { title: s`Has ${p.amount ?? 1} × ${names.item(p.item)}` };
    default: return undefined;
  }
}

function known({ title, detail }: StepText): StepText {
  return { title: title.map((part) => typeof part === 'string' ? part : { strong: filledWords(part.strong) }), detail: detail && filledWords(detail) };
}

/** Says in one sentence what a step does, with the names players know. */
export function describeEntry(entry: QxlEntry, names: Names): StepText {
  const text = entry.category === 'action' ? describeAction(entry, names) : entry.category === 'objective' ? describeObjective(entry, names) : describeCondition(entry, names);
  const described = known(text ?? fallback(entry));
  if (entry.category !== 'objective' || isWatcher(entry)) return described;
  const display = plainText(entry.params.display);
  return { title: described.title, detail: details(described.detail, display && `shown as “${shorten(display, 50)}”`, String(entry.params.optional) === 'true' && 'optional') };
}

/** An objective nobody is asked to do. It is only there to react to something. */
export function isWatcher(entry: QxlEntry) {
  return entry.category === 'objective' && String(entry.params.optional) === 'true' && String(entry.params.hidden) === 'true' && entry.type !== 'timer';
}

function fallback(entry: QxlEntry): StepText {
  if (entry.type === 'use_template') return { title: s`Template ${entry.params.template || '?'}` };
  const value = Object.entries(entry.params).find(([name, item]) => !['display', 'displayText', 'goal', 'hidden', 'optional'].includes(name) && ['string', 'number'].includes(typeof item) && item !== '')?.[1];
  const label = componentLabel(entry.category, entry.type);
  return { title: value == null ? [label] : join(`${label}: `, s`${shorten(plainText(value))}`) };
}

function details(...parts: Array<string | false | undefined | null>) {
  return parts.filter(Boolean).join(', ') || undefined;
}

function clock(hour: unknown, minute: unknown) {
  return `${hour ?? 0}:${String(minute ?? 0).padStart(2, '0')}`;
}

function shorten(text: string, length = 90) {
  return text.length > length ? `${text.slice(0, length - 1).trimEnd()}…` : text;
}

export type Outcome = { entryId: string; kind: 'fail' | 'finish' | 'jump'; stage?: string; when: string };

/** Everything in a stage that leaves it early, with the reason in words. */
export function stageOutcomes(doc: QxlDocument, stageId: string, names: Names): Outcome[] {
  const stage = doc.stages.find((item) => item.id === stageId);
  const outcomes: Outcome[] = [];
  const own = (id: unknown) => !id || String(id).toLowerCase() === names.self.toLowerCase();
  const visit = (entries: QxlEntry[], reasons: string[]) => entries.forEach((entry) => {
    const conditions = (entry.slots.conditions ?? []).map((condition) => lowerFirst(phraseText(describeEntry(condition, names).title)));
    if (entry.category === 'action' && entry.type === 'stop_event' && own(entry.params.event)) {
      outcomes.push({ entryId: entry.id, kind: String(entry.params.failed) === 'true' ? 'fail' : 'finish', when: reason([...reasons, ...conditions]) });
    } else if (entry.category === 'action' && entry.type === 'stage' && own(entry.params.id)) {
      outcomes.push({ entryId: entry.id, kind: 'jump', stage: String(entry.params.stage ?? '?'), when: reason([...reasons, ...conditions]) });
    }
    Object.entries(entry.slots).forEach(([slot, nested]) => {
      if (slot === 'conditions') return;
      visit(nested, entry.category === 'objective' ? [objectiveReason(entry, slot, names)] : [...reasons, ...conditions, ...(entry.type === 'delay' && slot === 'actions' ? [`after ${duration(entry.params.duration)}`] : [])]);
    });
  });
  if (stage) [stage.onStart, stage.objectives, stage.onFinish].forEach((entries) => visit(entries, []));
  return outcomes;
}

function objectiveReason(entry: QxlEntry, slot: string, names: Names) {
  if (slot === 'onExpire') return `the ${duration(entry.params.time ?? 60)} are up`;
  if (entry.type === 'kill_mob') return `${listed(entry.params.mobs ?? entry.params.mob, names.mob)} dies`;
  return slot === 'onConditionFail' ? 'a condition is not met' : `“${plainText(entry.params.display) || phraseText(describeEntry(entry, names).title)}” is done`;
}

/** The last reason is the deciding one, and the objective around it is only worth naming when nothing else is known. */
function reason(reasons: string[]) {
  return reasons.length > 1 ? reasons.slice(1).join(' and ') : reasons[0] ?? '';
}

function lowerFirst(text: string) {
  return text.charAt(0).toLowerCase() + text.slice(1);
}
