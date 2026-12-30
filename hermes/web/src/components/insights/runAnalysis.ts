/** Reads the recording of a dungeon run and answers questions about any part of it. Times are milliseconds since its start. */

type Section = { columns: string[]; texts: number[]; rows: unknown[][] };
type Row = Record<string, any>;
export type Range = [from: number, until: number];

export type Hit = { at: number; attacker: number | null; enemy: string | null; target: number | null; victim: string | null; source: string | null; cast: number | null; result: string; applied: number | null; requested: number | null; health: number | null; critical: boolean | null; cause: string | null; x: number | null; z: number | null };
export type Heal = { at: number; healer: number | null; target: number | null; other: string | null; source: string | null; cast: number | null; amount: number; applied: number };
export type Moment = { at: number; chamber: number; kind: string; player: number | null; by: number | null; details: Row };
export type Player = { seat: number; name: string; discipline: string | null; level: number | null; traits: string[]; skills: string[]; items: Row; powers: string[]; health: number };
export type Chamber = { number: number; from: number; until: number; kind: string; built: string | null; trial: string | null; twist: string | null; expected: number | null; seconds: number | null; enemies: string | null; x?: number; z?: number; width?: number; depth?: number };
export type Run = {
  about: Row; length: number; named: boolean; players: Player[]; chambers: Chamber[]; moments: Moment[];
  hits: Hit[]; heals: Heal[]; casts: Row[]; effects: Row[]; deaths: Row[]; stays: Row[]; bosses: Boss[]; health: HealthPoint[][];
};
/** Something with the same name can come back after its death, every life has its own points. */
export type Boss = { name: string; most: number; lives: Array<Array<[at: number, health: number]>> };
/** The health of a player after something happened to them. */
export type HealthPoint = { at: number; health: number; change: number; hit?: Hit; heal?: Heal; fell?: boolean };

const landed = (hit: Hit) => hit.result === 'HIT' || hit.result === 'KILL';
/** Later hits only know the class of a skill, which has the same name as the skill. */
export const skillOf = (source: string | null) => source === null ? 'unknown' : source.startsWith('class:') ? source.slice(Math.max(source.lastIndexOf('.'), source.lastIndexOf('$')) + 1) : source;
export const inside = <T extends { at: number }>(rows: T[], [from, until]: Range) => rows.filter((row) => row.at >= from && row.at <= until);
export function middle(values: number[]) {
  const sorted = [...values].sort((a, b) => a - b), half = sorted.length >> 1;
  return sorted.length ? sorted.length % 2 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2 : 0;
}

function rowsOf(section: Section | undefined, names: string[]): any[] {
  if (!section) return [];
  const texts = new Set(section.texts);
  return section.rows.map((row) => Object.fromEntries(section.columns.map((column, index) => [column, texts.has(index) && row[index] !== null ? names[row[index] as number] : row[index]])));
}

export function readRun(json: Row, nameOf: (discipline: string) => string): Run {
  const rows = (section: string) => rowsOf(json[section], json.names);
  const moments: Moment[] = rows('moments').map((moment) => ({ ...moment, details: moment.details ?? {} }));
  const hits: Hit[] = rows('hits').map((hit) => ({ ...hit, source: skillOf(hit.source) }));
  const heals: Heal[] = rows('heals').map((heal) => ({ ...heal, source: skillOf(heal.source) }));
  const fights = rows('fights'), builds = rows('players');
  // Without names, two players of the same discipline still have to be told apart.
  const labels = builds.map((build) => json.group?.[build.seat] ?? (build.discipline ? nameOf(build.discipline) : 'Player'));
  const players: Player[] = builds.map((build, index) => ({
    seat: build.seat, name: labels.filter((label) => label === labels[index]).length > 1 ? `${labels[index]} ${labels.slice(0, index + 1).filter((label) => label === labels[index]).length}` : labels[index],
    discipline: build.discipline, level: build.level, traits: build.traits ?? [], skills: build.skills ?? [], items: build.items ?? {}, powers: build.powers ? build.powers.split(',') : [],
    health: Math.max(0, ...fights.filter((fight) => fight.player === build.seat).map((fight) => fight.health ?? 0)) || Math.max(1, ...hits.filter((hit) => hit.target === build.seat && landed(hit)).map((hit) => (hit.health ?? 0) + (hit.applied ?? 0)))
  }));
  const last = Math.max(0, ...[hits, heals, moments].map((list) => list.length ? list[list.length - 1].at : 0));
  const length = Math.max(json.run.length_ms || 0, last, 1000);
  const run: Run = {
    about: json.run, length, named: Boolean(json.group), players, moments, hits, heals, chambers: chambersOf(moments, length), casts: rows('casts').map((cast) => ({ ...cast, spell: skillOf(cast.spell) })),
    effects: rows('effects'), deaths: rows('deaths').map((death) => ({ ...death, source: skillOf(death.source) })), stays: rows('stays'), bosses: bossesOf(hits), health: []
  };
  run.health = players.map((player) => healthOf(run, player));
  return run;
}

function chambersOf(moments: Moment[], length: number): Chamber[] {
  const starts = moments.filter((moment) => moment.kind === 'chamber');
  return starts.map((start, index) => {
    const until = starts[index + 1]?.at ?? length, { x, z, width, depth, kind, built, trial, twist, expected, enemies } = start.details;
    const clear = moments.find((moment) => moment.kind === 'clear' && moment.chamber === start.chamber && moment.at >= start.at && moment.at <= until);
    return { number: start.chamber, from: start.at, until, kind: kind ?? 'fight', built: built ?? null, trial: trial ?? null, twist: twist ?? null, expected: expected ?? null, enemies: enemies ?? null, seconds: clear?.details.seconds ?? null, x, z, width, depth };
  });
}

/** Enemies that exist only once lose health all the time, a horde of the same kind goes up and down. */
function bossesOf(hits: Hit[]): Boss[] {
  const enemies = new Map<string, Array<[number, number]>>(), before = new Map<string, number>();
  for (const hit of hits) {
    if (!hit.victim || !landed(hit) || hit.health === null) continue;
    if (!enemies.has(hit.victim)) enemies.set(hit.victim, []);
    enemies.get(hit.victim)!.push([hit.at, hit.health]);
    before.set(hit.victim, Math.max(before.get(hit.victim) ?? 0, hit.health + (hit.applied ?? 0)));
  }
  return [...enemies].filter(([, points]) => points.length >= 30 && points.filter(([, health], index) => index && health > points[index - 1][1]).length < points.length * .1)
    .map(([name, points]) => ({ name, most: before.get(name)!, lives: livesOf(points, before.get(name)!) }));
}

/** A new life starts after a death, or when most of the health is back at once because the fight started again. */
function livesOf(points: Array<[number, number]>, most: number) {
  const lives: Boss['lives'] = [];
  points.forEach((point, index) => {
    const last = points[index - 1]?.[1];
    if (last === undefined || (point[1] > last && (last <= 0 || point[1] - last > most * .5))) lives.push([]);
    lives[lives.length - 1].push(point);
  });
  return lives;
}

/** Hits say how much health is left. In between, the health is what the heals add to that. */
function healthOf(run: Run, player: Player): HealthPoint[] {
  const events = [
    ...run.hits.filter((hit) => hit.target === player.seat && landed(hit) && hit.health !== null).map((hit) => ({ at: hit.at, hit })),
    ...run.heals.filter((heal) => heal.target === player.seat).map((heal) => ({ at: heal.at, heal })),
    ...run.moments.filter((moment) => (moment.kind === 'revive' || moment.kind === 'restart') && (moment.player === player.seat || moment.player === null)).map((moment) => ({ at: moment.at }))
  ] as Array<{ at: number; hit?: Hit; heal?: Heal }>;
  events.sort((a, b) => a.at - b.at);
  const points: HealthPoint[] = [{ at: 0, health: player.health, change: 0 }];
  for (const { at, hit, heal } of events) {
    const health = points[points.length - 1].health;
    if (hit) points.push({ at, health: Math.max(0, hit.health!), change: -hit.applied!, hit, fell: hit.result === 'KILL' });
    else if (heal) points.push({ at, health: Math.min(player.health, health + heal.applied), change: heal.applied, heal });
    // How much health somebody has after getting up shows only with the next hit.
    else points.push({ at, health: Math.max(health, player.health * .5), change: 0 });
  }
  return points;
}

/** Damage or healing per second over the range, one row of values per player. */
export function perSecond(run: Run, kind: 'damage' | 'taken' | 'healing', [from, until]: Range, steps = 150) {
  const step = Math.max(1000, (until - from) / steps), amount = Math.max(1, Math.ceil((until - from) / step));
  const values = run.players.map(() => new Array<number>(amount).fill(0));
  const add = (seat: number | null, at: number, value: number) => {
    if (seat !== null && at >= from && at <= until) values[seat][Math.min(amount - 1, Math.floor((at - from) / step))] += value;
  };
  if (kind === 'healing') for (const heal of run.heals) add(heal.healer, heal.at, heal.applied);
  else for (const hit of run.hits) {
    if (!landed(hit)) continue;
    if (kind === 'damage' && hit.target === null) add(hit.attacker, hit.at, hit.applied ?? 0);
    if (kind === 'taken' && hit.attacker === null) add(hit.target, hit.at, hit.applied ?? 0);
  }
  // A short average keeps single hits from hiding the course of the fight.
  const width = Math.max(3, Math.round(5000 / step));
  return { step, values: values.map((row) => row.map((_, index) => {
    const some = row.slice(Math.max(0, index - width + 1), index + 1);
    return some.reduce((sum, value) => sum + value, 0) / some.length / step * 1000;
  })) };
}

/** Seconds of the range in which somebody fought, so breaks do not make everyone look weak. */
export function fought(run: Run, range: Range) {
  const seconds = new Set(inside(run.hits, range).map((hit) => Math.floor(hit.at / 1000)));
  let total = 0, last = -Infinity;
  for (const second of [...seconds].sort((a, b) => a - b)) {
    total += Math.min(second - last, 5) === 5 ? 1 : second - last;
    last = second;
  }
  return Math.max(1, total);
}

export function playerTotals(run: Run, range: Range) {
  const hits = inside(run.hits, range), heals = inside(run.heals, range), casts = inside(run.casts as Hit[], range) as Row[], moments = inside(run.moments, range), seconds = fought(run, range);
  return run.players.map((player) => {
    const dealt = hits.filter((hit) => hit.attacker === player.seat && hit.target === null && landed(hit)), taken = hits.filter((hit) => hit.target === player.seat && hit.attacker === null);
    const healed = heals.filter((heal) => heal.healer === player.seat), sum = (rows: any[], column: string) => rows.reduce((total, row) => total + (row[column] ?? 0), 0);
    const mine = moments.filter((moment) => moment.player === player.seat);
    return {
      player, seconds, damage: sum(dealt, 'applied'), criticals: dealt.length ? dealt.filter((hit) => hit.critical).length / dealt.length : 0, kills: dealt.filter((hit) => hit.result === 'KILL').length,
      biggest: Math.max(0, ...dealt.map((hit) => hit.applied ?? 0)), taken: sum(taken.filter(landed), 'applied'), dodged: taken.filter((hit) => hit.result === 'DODGED').length,
      healing: sum(healed, 'applied'), raw: sum(healed, 'amount'), received: sum(heals.filter((heal) => heal.target === player.seat), 'applied'),
      casts: casts.filter((cast) => cast.player === player.seat && cast.outcome === 'CAST').length,
      falls: mine.filter((moment) => moment.kind === 'fall').length, revived: moments.filter((moment) => moment.kind === 'revive' && moment.by === player.seat).length
    };
  });
}

function grouped<T>(rows: T[], key: (row: T) => string) {
  const groups = new Map<string, T[]>();
  for (const row of rows) {
    const name = key(row);
    if (groups.has(name)) groups.get(name)!.push(row);
    else groups.set(name, [row]);
  }
  return groups;
}

/** What players did to enemies, by skill. Hits on enemies that cannot be hurt again so soon are lost. */
export function damageBySkill(run: Run, range: Range, seat: number | null) {
  const hits = inside(run.hits, range).filter((hit) => hit.attacker !== null && hit.target === null && (seat === null || hit.attacker === seat));
  const casts = grouped((inside(run.casts as Hit[], range) as Row[]).filter((cast) => cast.outcome === 'CAST'), (cast) => cast.player + '|' + cast.spell);
  return [...grouped(hits, (hit) => hit.attacker + '|' + hit.source)].map(([key, all]) => {
    const good = all.filter(landed), damage = good.reduce((sum, hit) => sum + (hit.applied ?? 0), 0);
    return {
      player: run.players[all[0].attacker!], skill: all[0].source!, damage, hits: good.length, lost: all.filter((hit) => hit.result === 'HURT_IMMUNITY').length, tried: all.length, casts: casts.get(key)?.length ?? 0,
      criticals: good.length ? good.filter((hit) => hit.critical).length / good.length : 0, most: Math.max(0, ...good.map((hit) => hit.applied ?? 0)), kills: good.filter((hit) => hit.result === 'KILL').length
    };
  });
}

export function damageByEnemy(run: Run, range: Range, seat: number | null) {
  const hits = inside(run.hits, range).filter((hit) => hit.victim !== null && landed(hit) && (seat === null || hit.attacker === seat));
  return [...grouped(hits, (hit) => hit.victim!)].map(([enemy, all]) => ({ enemy, damage: all.reduce((sum, hit) => sum + (hit.applied ?? 0), 0), hits: all.length, kills: all.filter((hit) => hit.result === 'KILL').length, first: all[0].at, last: all[all.length - 1].at }));
}

/** What enemies did to players. Falling and the like have no attacker, but a cause. */
export function attacks(run: Run, range: Range, seat: number | null) {
  const hits = inside(run.hits, range).filter((hit) => hit.target !== null && hit.attacker === null && (seat === null || hit.target === seat));
  return [...grouped(hits, (hit) => hit.enemy === null ? `|${hit.cause}` : `${hit.enemy}|${hit.source}`)].map(([key, all]) => {
    const good = all.filter(landed), [enemy, attack] = key.split('|');
    return {
      enemy, attack, damage: good.reduce((sum, hit) => sum + (hit.applied ?? 0), 0), hits: good.length, tried: all.length, most: Math.max(0, ...good.map((hit) => hit.applied ?? 0)), dodged: all.filter((hit) => hit.result === 'DODGED').length,
      absorbed: all.filter((hit) => hit.result === 'ABSORBED').length, falls: good.filter((hit) => hit.result === 'KILL').length, resisted: good.reduce((sum, hit) => sum + Math.max(0, (hit.requested ?? 0) - (hit.applied ?? 0)), 0)
    };
  });
}

const AT_ONCE = 500;

export function healing(run: Run, range: Range, seat: number | null) {
  const heals = inside(run.heals, range).filter((heal) => heal.healer !== null && (seat === null || heal.healer === seat));
  return [...grouped(heals, (heal) => heal.healer + '|' + heal.source)].map(([, all]) => {
    const casts = [...grouped(all.filter((heal) => heal.cast !== null), (heal) => String(heal.cast)).values()], sum = (rows: Heal[], column: 'amount' | 'applied') => rows.reduce((total, heal) => total + heal[column], 0);
    return {
      player: run.players[all[0].healer!], skill: all[0].source!, raw: sum(all, 'amount'), healed: sum(all, 'applied'), self: sum(all.filter((heal) => heal.target === heal.healer), 'applied'), casts: casts.length,
      perCast: middle(casts.map((cast) => sum(cast, 'amount'))), atOnce: middle(casts.map((cast) => sum(cast.filter((heal) => heal.at - cast[0].at <= AT_ONCE), 'amount'))),
      lasting: middle(casts.map((cast) => (cast[cast.length - 1].at - cast[0].at) / 1000)), targets: new Set(all.map((heal) => heal.target ?? heal.other)).size
    };
  });
}

/** How much of the healing between two players landed. */
export function healingBetween(run: Run, range: Range) {
  const heals = inside(run.heals, range).filter((heal) => heal.healer !== null && heal.target !== null);
  return run.players.map((healer) => run.players.map((target) => heals.filter((heal) => heal.healer === healer.seat && heal.target === target.seat).reduce((sum, heal) => ({ raw: sum.raw + heal.amount, healed: sum.healed + heal.applied }), { raw: 0, healed: 0 })));
}

export type LowMoment = { at: number; player: Player; health: number; lowest: number; wait: number | null; heal: Heal | null; end: 'healed' | 'fell' | 'none'; until: number; hit: Hit };

/** Each time a player dropped below a share of their health, and how long the next heal took. */
export function lowMoments(run: Run, range: Range, share: number, others = false): LowMoment[] {
  const found: LowMoment[] = [];
  for (const player of run.players) {
    const limit = player.health * share;
    let open: LowMoment | null = null, before = player.health;
    for (const point of run.health[player.seat]) {
      // Between two hits health also comes back by itself.
      const previous = point.hit ? Math.max(before, point.health + (point.hit.applied ?? 0)) : before;
      if (open && point.hit && previous >= limit) open = null;
      if (!open && point.hit && point.health < limit && previous >= limit) found.push(open = { at: point.at, player, health: point.health, lowest: point.health, wait: null, heal: null, end: 'none', until: point.at, hit: point.hit });
      if (open) {
        open.lowest = Math.min(open.lowest, point.health);
        open.until = point.at;
        if (open.wait === null && point.heal && point.heal.applied > 0 && (!others || point.heal.healer !== player.seat)) Object.assign(open, { wait: point.at - open.at, heal: point.heal, end: 'healed' });
        if (point.fell) {
          if (open.wait === null) open.end = 'fell';
          open = null;
        } else if (point.health >= limit) open = null;
      }
      before = point.health;
    }
  }
  return inside(found, range).sort((a, b) => a.at - b.at);
}

export function falls(run: Run, range: Range) {
  return inside(run.moments, range).filter((moment) => moment.kind === 'fall' && moment.player !== null).map((moment) => {
    const points = run.health[moment.player!], last = points.findLast((point) => point.fell && Math.abs(point.at - moment.at) < 2000);
    const end = last?.at ?? moment.at, up = run.moments.find((other) => other.at > moment.at && (other.kind === 'revive' && other.player === moment.player || other.kind === 'restart'));
    return { at: moment.at, player: run.players[moment.player!], hit: last?.hit ?? null, recap: points.filter((point) => (point.hit || point.heal) && point.at <= end && point.at > end - 10000), down: up ? (up.at - moment.at) / 1000 : null, by: up?.by ?? null };
  });
}

export function castsBySkill(run: Run, range: Range, seat: number | null) {
  const casts = (inside(run.casts as Hit[], range) as Row[]).filter((cast) => seat === null || cast.player === seat);
  return [...grouped(casts, (cast) => cast.player + '|' + cast.spell)].map(([, all]) => ({
    player: run.players[all[0].player], skill: all[0].spell as string, casts: all.filter((cast) => cast.outcome === 'CAST').length,
    failed: Object.fromEntries([...grouped(all.filter((cast) => !['CAST', 'RECAST'].includes(cast.outcome)), (cast) => cast.outcome)].map(([outcome, some]) => [outcome, some.length])) as Record<string, number>
  }));
}

/** The time an effect was active on somebody. Effects that overlap count once. */
export function effectsByName(run: Run, range: Range) {
  const effects = run.effects.filter((effect) => effect.at <= range[1] && effect.at + (effect.lasted ?? 0) >= range[0]);
  return [...grouped(effects, (effect) => `${effect.effect}|${effect.target === null ? 'enemies' : 'players'}`)].map(([key, all]) => {
    const uptime = run.players.map((player) => {
      let total = 0, end = range[0];
      for (const effect of all.filter((some) => some.target === player.seat).sort((a, b) => a.at - b.at)) {
        const until = Math.min(range[1], effect.at + (effect.lasted ?? 0));
        total += Math.max(0, until - Math.max(end, effect.at));
        end = Math.max(end, until);
      }
      return total / Math.max(1, range[1] - range[0]);
    });
    return { effect: key.split('|')[0], onPlayers: key.endsWith('|players'), positive: Boolean(all[0].positive), times: all.length, stacks: Math.max(...all.map((effect) => effect.stacks ?? 1)), lasted: middle(all.map((effect) => (effect.lasted ?? 0) / 1000)), cleansed: all.filter((effect) => effect.ended === 'REMOVED').length, uptime,
      from: [...new Set(all.map((effect) => effect.caster !== null ? run.players[effect.caster].name : effect.enemy).filter(Boolean))] as string[] };
  });
}

/** Where players were in a chamber, in seconds per block. Every known place counts until the next one. */
export function presence(run: Run, chamber: Chamber, range: Range, seat: number | null, what: 'time' | 'taken') {
  const width = chamber.width ?? 48, depth = chamber.depth ?? 48, cells = new Float64Array(width * depth), from = Math.max(chamber.from, range[0]), until = Math.min(chamber.until, range[1]);
  const add = (x: number, z: number, value: number) => {
    const column = x - chamber.x!, line = z - chamber.z!;
    if (column < 0 || line < 0 || column >= width || line >= depth) return;
    // A step in each direction is less than what a position is off by.
    let total = 0;
    const near: Array<[number, number]> = [];
    for (let dz = -2; dz <= 2; dz++) for (let dx = -2; dx <= 2; dx++) {
      const c = Math.floor(column) + dx, l = Math.floor(line) + dz;
      if (c < 0 || l < 0 || c >= width || l >= depth) continue;
      const weight = Math.exp(-(dx * dx + dz * dz) / 2.5);
      near.push([l * width + c, weight]);
      total += weight;
    }
    for (const [cell, weight] of near) cells[cell] += value * weight / total;
  };
  if (chamber.x === undefined || until <= from) return { width, depth, cells };
  for (const player of run.players) {
    if (seat !== null && player.seat !== seat) continue;
    if (what === 'taken') {
      for (const hit of inside(run.hits, [from, until])) if (hit.target === player.seat && hit.attacker === null && landed(hit) && hit.x !== null) add(hit.x, hit.z!, hit.applied ?? 0);
      continue;
    }
    const places = inside([...run.stays.filter((stay) => stay.player === player.seat), ...run.casts.filter((cast) => cast.player === player.seat && cast.x !== null && cast.x !== undefined),
      ...run.hits.filter((hit) => hit.target === player.seat && hit.x !== null)] as Array<{ at: number; x: number; z: number }>, [from, until]).sort((a, b) => a.at - b.at);
    places.forEach((place, index) => add(place.x, place.z, Math.min(5, ((places[index + 1]?.at ?? until) - place.at) / 1000)));
  }
  return { width, depth, cells };
}
