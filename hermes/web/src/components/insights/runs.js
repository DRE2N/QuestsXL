import { attacks, castsBySkill, damageByEnemy, damageBySkill, effectsByName, falls, fought, healing, healingBetween, inside, lowMoments, middle, perSecond, playerTotals, presence, readRun } from './runAnalysis'

export const dungeonsMarkup = `<section data-view="dungeons" hidden>
    <h2 tabindex="-1">Dungeons</h2>
    <form id="runs-filter" class="choices" autocomplete="off">
      <label>Dungeon <select name="dungeon"></select></label><label>Players <select name="size"></select></label><label>Level <select name="level"></select></label>
      <label>Result <select name="won"></select></label><label>Version <select name="version"></select></label>
    </form>
    <div id="runs-tiles" class="tiles"></div>
    <div id="runs-tabs" class="tabs"></div>
    <div id="runs-body"></div>
  </section>
  <section data-view="dungeonrun" hidden>
    <a class="back" href="#dungeons">All runs</a>
    <h2 id="run-name" tabindex="-1"></h2>
    <p id="run-about" class="basis"></p>
    <div id="run-tiles" class="tiles"></div>
    <div id="run-range" class="chips" role="group" aria-label="Part of the run"></div>
    <div id="run-time" class="plot timeline"></div>
    <div id="run-legend" class="legend"></div>
    <div class="sticky"><div id="run-tabs" class="tabs"></div><div id="run-players" class="chips" role="group" aria-label="Player"></div></div>
    <div id="run-body"></div>
  </section>`

/** Players keep their color everywhere on the page. */
const colors = ['#338ced', '#e76624', '#00a888', '#d28e05', '#e24d8b', '#0aac23', '#9887ef', '#eb6263']
const colorOf = seat => colors[seat] || '#8c8c8c'
const heat = [[122, 44, 0], [184, 74, 0], [240, 122, 26], [255, 176, 96], [255, 230, 200]]
const kinds = {fight:'Fight', guardian:'Guardian', trial:'Trial', rest:'Rest', shop:'Shop', secret:'Secret'}
const failures = {COOLDOWN:'Cooldown', NO_ENERGY:'No energy', NO_TARGET:'No target', REQUIREMENT:'Condition', CANCELLED:'Cancelled'}
const enoughRuns = 5

/** The pages about dungeons. The kit has the building blocks of the other pages. */
export function dungeonPages(root, kit) {
  const {element, table, measure, part, explain, showTip, hideTip, facts, number, rough, percent, count, readable, attackName:enemyAttack, discipline, duration, moment, day, fileLink, skillLink, enemyLink, sum, highest} = kit
  const $ = id => root.querySelector('#' + id)
  const title = text => text && text[0].toUpperCase() + text.slice(1)
  const kindOf = kind => kinds[kind] || title(readable(kind || 'fight'))
  const clock = milliseconds => { const seconds = Math.max(0, Math.round(milliseconds / 1000)); return `${Math.floor(seconds / 60)}:${String(seconds % 60).padStart(2, '0')}` }
  const wait = milliseconds => number(milliseconds / 1000, 1) + ' s'
  const share = (value, all) => all ? value / all : 0
  const plain = (name, value, text) => [name, value, text || (row => rough(value(row)))]
  const attackName = row => row.enemy ? enemyAttack(row.attack) : title(readable(row.attack === 'null' ? 'unknown' : row.attack))
  const enemyName = row => row.enemy ? enemyLink(row.enemy) : 'Surroundings'
  const attackColumns = [['Attack', row => row.attack, attackName], ['Enemy', row => row.enemy, enemyName]]
  const block = (heading, parent, wide = false) => element('div', null, part(heading, parent), {class:wide ? 'table wide' : 'table'})
  const dungeonLink = name => fileLink('dungeons', name)
  const powerName = id => title(readable(id))

  function tabs(target, names, current, choose) {
    target.replaceChildren()
    const group = element('div', null, target, {role:'group', 'aria-label':'Show'})
    for (const name of names) element('button', name, group, {type:'button', 'aria-pressed':String(name === current)}).onclick = () => choose(name)
  }
  function tiles(target, values) {
    target.replaceChildren()
    for (const [name, value, more] of values) {
      const tile = element('div', null, target)
      element('span', name, tile)
      element('strong', value, tile)
      element('small', more || '', tile)
    }
  }
  /** A player with the color that the charts use. */
  function playerCell(player, cell) {
    const name = element('span', null, cell, {class:'player'})
    element('i', null, name).style.background = colorOf(player.seat)
    name.append(player.name)
  }

  // -- All runs

  let overviewTab = 'Runs', chosenSkill = ''
  const chosen = {}

  function overview(data) {
    const all = data.dungeonruns, form = $('runs-filter')
    const options = {
      dungeon:['All', [...new Set(all.map(run => run.dungeon))].sort(), readable], size:['All', [...new Set(all.map(run => run.size))].sort((a, b) => a - b), String], level:['All', [...new Set(all.map(run => run.level))].sort((a, b) => a - b), String],
      won:['All', ['true', 'false'], value => value === 'true' ? 'Won' : 'Lost'], version:['All', [...new Set(all.map(run => run.version))].filter(Boolean), String]
    }
    for (const [name, [first, values, text]] of Object.entries(options)) {
      const select = form.elements[name]
      select.replaceChildren()
      element('option', first, select, {value:''})
      for (const value of values) element('option', text(value), select, {value:String(value)})
      select.value = values.map(String).includes(chosen[name]) ? chosen[name] : ''
    }
    form.onchange = () => {
      Object.assign(chosen, Object.fromEntries(new FormData(form)))
      draw()
    }
    form.onsubmit = event => event.preventDefault()

    const pages = {Runs:runList, Dungeons:dungeonList, Chambers:chamberList, Attacks:attackList, Disciplines:disciplineList, Skills:skillList, Healing:healList, Traits:traitList, Powers:powerList}
    function draw() {
      const values = Object.fromEntries(new FormData(form)), runs = all.filter(run => Object.entries(values).every(([name, value]) => !value || String(run[name]) === value)), won = runs.filter(run => run.won)
      tiles($('runs-tiles'), [['Runs', number(runs.length)], ['Won', runs.length ? percent(won.length / runs.length) : '–'], ['Median time won', won.length ? clock(middle(won.map(run => run.seconds)) * 1000) : '–'],
        ['Falls per run', runs.length ? number(sum(runs, run => run.falls) / runs.length, 1) : '–']])
      tabs($('runs-tabs'), Object.keys(pages), overviewTab, name => {
        overviewTab = name
        draw()
      })
      $('runs-body').replaceChildren()
      if (runs.length) pages[overviewTab]($('runs-body'), runs, draw)
      else element('p', 'No runs', $('runs-body'), {class:'nothing'})
    }
    draw()
  }

  const inner = parent => element('div', null, parent, {class:'table'})
  const digests = runs => runs.filter(run => run.digest)
  const minutes = run => (run.fought || run.seconds || 1) / 60
  /** Every player of every run with their totals. */
  const fighters = runs => digests(runs).flatMap(run => run.digest.players.map((player, seat) => ({...player, run, seat, powers:run.players?.[seat]?.powers || '', seconds:minutes(run) * 60})))
  const result = run => run.won ? 'Won' : 'Lost'
  const reached = run => share(run.cleared, run.length)
  const groupBy = (rows, key) => [...Map.groupBy(rows, key)]
  const wonShare = rows => share(rows.filter(run => run.won).length, rows.length)
  const medianTime = rows => middle(rows.filter(run => run.won).map(run => run.seconds))
  const timeText = seconds => seconds ? clock(seconds * 1000) : '–'

  function runList(body, runs) {
    runDots(element('div', null, body, {class:'plot'}), runs)
    table(inner(body), runs, [
      ['Dungeon', row => row.dungeon, row => element('a', readable(row.dungeon), null, {href:'#dungeonrun=' + row.id})], ['When', row => row.ended, row => moment(row.ended)], ['Result', row => row.won ? 2 : reached(row), row => row.won ? 'Won' : `Lost, ${row.cleared} of ${row.length ?? '?'}`],
      ['Level', row => row.level], ['Time', row => row.seconds, row => timeText(row.seconds)], ['Falls', row => row.falls],
      ['Players', row => row.size, row => row.players?.[0]?.name ? row.players.map(player => player.name).join(', ') : row.digest ? row.digest.players.map(player => player.discipline ? discipline(player.discipline) : '?').join(', ') : String(row.size)]
    ], {limit:25, things:'runs'})
  }

  /** One dot per run. Lost runs are hollow. */
  function runDots(target, runs) {
    const width = target.clientWidth, height = 220, left = 46, bottom = 26, dates = runs.map(run => new Date(run.ended).getTime()), first = Math.min(...dates), last = Math.max(...dates), most = highest(runs, run => run.seconds) * 1.08 || 1
    const x = time => last === first ? (left + width) / 2 : left + 10 + (time - first) / (last - first) * (width - left - 20), y = seconds => 10 + (1 - seconds / most) * (height - bottom - 10)
    const svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, height, role:'img', 'aria-label':'Time of each run'})
    for (const step of ticks(most * 1000, 4)) {
      element('line', null, svg, {class:'grid', x1:left, x2:width, y1:y(step / 1000), y2:y(step / 1000)})
      element('text', clock(step), svg, {x:left - 8, y:y(step / 1000) + 4, 'text-anchor':'end'})
    }
    element('text', day(first), svg, {x:left, y:height - 6})
    if (last > first) element('text', day(last), svg, {x:width, y:height - 6, 'text-anchor':'end'})
    for (const run of runs) {
      const link = element('a', null, svg, {href:'#dungeonrun=' + run.id, 'aria-label':`${readable(run.dungeon)}, ${result(run)}, ${timeText(run.seconds)}`}), place = {cx:x(new Date(run.ended).getTime()), cy:y(run.seconds)}
      element('circle', null, link, {...place, r:5, class:run.won ? '' : 'lost'})
      explain(element('circle', null, link, {...place, r:12, class:'reach'}), `${readable(run.dungeon)}\n${moment(run.ended)}\n${facts(result(run), timeText(run.seconds), count(run.size, 'player'), count(run.falls, 'fall'))}`)
    }
    const legend = element('div', null, target, {class:'legend'})
    for (const [name, look] of [['Won', 'dot'], ['Lost', 'dot hollow']]) {
      const entry = element('span', null, legend)
      element('i', null, entry, {class:look})
      entry.append(name)
    }
  }

  function dungeonList(body, runs) {
    const columns = (name, value, text) => [[name, value, text], ['Runs', row => row.runs.length], measure('Won', [], row => wonShare(row.runs), row => percent(wonShare(row.runs)), {most:1}), ['Median time won', row => medianTime(row.runs), row => timeText(medianTime(row.runs))],
      plain('Falls per run', row => sum(row.runs, run => run.falls) / row.runs.length, row => number(sum(row.runs, run => run.falls) / row.runs.length, 1)), ['Chambers cleared', row => middle(row.runs.map(reached)), row => percent(middle(row.runs.map(reached)))]]
    const few = row => row.runs.length < enoughRuns, rows = key => groupBy(runs, key).map(([name, some]) => ({name, runs:some}))
    table(inner(body), rows(run => run.dungeon), columns('Dungeon', row => row.name, row => dungeonLink(row.name)), {weak:few})
    table(block('By number of players', body), rows(run => run.size), columns('Players', row => row.name, row => String(row.name)), {weak:few, sorted:0})
    table(block('By level', body), rows(run => run.level), columns('Level', row => row.name, row => String(row.name)), {weak:few, sorted:0})
    table(block('By version', body), rows(run => `${run.dungeon}|${run.version}`).map(row => ({...row, last:row.runs[0].ended})),
      [...columns('Dungeon', row => row.name, row => `${readable(row.runs[0].dungeon)}, ${row.runs[0].version}`), ['Last run', row => row.last, row => day(row.last)]], {weak:few, sorted:6})
  }

  function chamberList(body, runs) {
    const visits = runs.flatMap(run => (run.chambers || []).map(chamber => ({...chamber, run, lost:!run.won && chamber.chamber === run.cleared})))
    const columns = (name, text) => [[name, row => row.name, text], ['Visits', row => row.all.length], ['Median time', row => row.time, row => row.time ? duration(row.time) : '–'], ['Expected', row => row.expected, row => row.expected ? duration(row.expected) : '–'],
      null, ['Wipes', row => row.wipes], ['Runs lost here', row => row.lost]]
    const rows = (some, key) => groupBy(some, key).map(([name, all]) => ({name, all, time:middle(all.filter(visit => visit.seconds).map(visit => visit.seconds)), expected:middle(all.filter(visit => visit.expected).map(visit => visit.expected)),
      falls:sum(all, visit => visit.falls) / all.length, wipes:sum(all, visit => visit.wipes), lost:all.filter(visit => visit.lost).length}))
    const show = (target, some, key, name, text) => {
      const list = rows(some, key), made = columns(name, text)
      made[4] = measure('Falls per visit', list, row => row.falls, row => number(row.falls, 1))
      table(target, list, made, {weak:row => row.all.length < enoughRuns, limit:20, things:'chambers', sorted:4})
    }
    show(inner(body), visits.filter(visit => visit.built), visit => visit.built, 'Chamber', row => fileLink('chambers', row.name))
    show(block('By kind', body), visits, visit => visit.kind || 'fight', 'Kind', row => kindOf(row.name))
    show(block('By place in the run', body), visits, visit => visit.chamber + 1, 'Chamber', row => String(row.name))
    for (const [name, key] of [['Trials', 'trial'], ['Twists', 'twist']]) if (visits.some(visit => visit[key])) show(block(name, body), visits.filter(visit => visit[key]), visit => visit[key], name.slice(0, -1), row => title(readable(row.name)))
  }

  function attackList(body, runs) {
    const known = digests(runs), found = new Map()
    for (const run of known) for (const [key, attack] of Object.entries(run.digest.attacks)) {
      if (!found.has(key)) found.set(key, {enemy:key.split('|')[0], attack:key.split('|')[1], runs:0, hits:0, damage:0, dodged:0, falls:0, most:0})
      const row = found.get(key)
      row.runs++
      for (const value of ['hits', 'damage', 'dodged', 'falls']) row[value] += attack[value] || 0
      row.most = Math.max(row.most, attack.most || 0)
    }
    const rows = [...found.values()]
    table(inner(body), rows, [...attackColumns, measure('Falls', rows, row => row.falls, row => number(row.falls)), ['Damage per run', row => row.damage / row.runs, row => rough(row.damage / row.runs)], ['Per hit', row => share(row.damage, row.hits), row => rough(share(row.damage, row.hits))],
      ['Highest', row => row.most, row => rough(row.most)], ['Dodged', row => share(row.dodged, row.hits + row.dodged), row => percent(share(row.dodged, row.hits + row.dodged))], ['Runs', row => row.runs]], {sorted:2, limit:25, things:'attacks', weak:row => row.hits < 10})
  }

  function disciplineList(body, runs) {
    const rows = groupBy(fighters(runs).filter(player => player.discipline), player => player.discipline).map(([name, all]) => ({name, all, damage:middle(all.map(one => one.damage / one.seconds)), taken:middle(all.map(one => one.taken / one.seconds)), healing:middle(all.map(one => one.healing / one.seconds)),
      wasted:share(sum(all, one => one.overheal), sum(all, one => one.healing + one.overheal)), won:share(all.filter(one => one.run.won).length, all.length), level:middle(all.map(one => one.level || 0))}))
    table(inner(body), rows, [['Discipline', row => row.name, row => fileLink('disciplines', row.name, discipline(row.name))], measure('Damage per second', rows, row => row.damage, row => rough(row.damage)), ['Taken per second', row => row.taken, row => rough(row.taken)],
      measure('Healing per second', rows, row => row.healing, row => rough(row.healing)), ['Overheal', row => row.wasted, row => row.wasted ? percent(row.wasted) : '–'], ['Won', row => row.won, row => percent(row.won)], ['Level', row => row.level, row => number(row.level)], ['Played', row => row.all.length]], {weak:row => row.all.length < enoughRuns})
    element('p', 'Medians, while fighting', body, {class:'key'})
  }

  const totals = ['casts', 'hits', 'damage', 'healing', 'overheal', 'healed', 'atOnce']
  /** Each skill with what everyone together did with it. */
  function skillTotals(players) {
    const found = new Map()
    for (const player of players) for (const [name, skill] of Object.entries(player.skills)) {
      const key = `${player.discipline}|${name}`
      if (!found.has(key)) found.set(key, {name, discipline:player.discipline, players:0, all:0, seconds:0, ...Object.fromEntries(totals.map(total => [total, 0]))})
      const row = found.get(key)
      row.players++
      row.all += player.damage
      row.seconds += player.seconds
      for (const total of totals) row[total] += skill[total] || 0
    }
    return [...found.values()]
  }
  const skillColumns = [['Skill', row => row.name, row => skillLink(row.name)], ['Discipline', row => row.discipline || '', row => row.discipline ? discipline(row.discipline) : '–']]
  const wastedOf = row => share(row.overheal, row.healing + row.overheal)

  function skillList(body, runs) {
    const rows = skillTotals(fighters(runs)).filter(row => row.damage > 0)
    table(inner(body), rows, [...skillColumns, measure('Share of damage', rows, row => share(row.damage, row.all), row => percent(share(row.damage, row.all)), {most:1}), ['Damage per use', row => share(row.damage, row.casts), row => row.casts ? rough(row.damage / row.casts) : '–'],
      ['Damage per hit', row => share(row.damage, row.hits), row => rough(share(row.damage, row.hits))], ['Hits per use', row => share(row.hits, row.casts), row => row.casts ? number(row.hits / row.casts, 1) : '–'], ['Uses per minute', row => row.casts / row.seconds * 60, row => row.casts ? number(row.casts / row.seconds * 60, 1) : '–'],
      ['Players', row => row.players]], {sorted:2, limit:25, things:'skills', weak:row => row.players < enoughRuns})
  }

  function healList(body, runs) {
    const rows = skillTotals(fighters(runs)).filter(row => row.healing + row.overheal > 0)
    table(inner(body), rows, [...skillColumns, ['Healed per minute', row => row.healing / row.seconds * 60, row => rough(row.healing / row.seconds * 60)], measure('Overheal', rows, wastedOf, row => percent(wastedOf(row)), {most:1}),
      ['Cast per use', row => share(row.healing + row.overheal, row.healed), row => row.healed ? rough((row.healing + row.overheal) / row.healed) : '–'], ['At once', row => share(row.atOnce, row.healed), row => row.healed ? rough(row.atOnce / row.healed) : '–'],
      ['Uses per minute', row => row.casts / row.seconds * 60, row => row.casts ? number(row.casts / row.seconds * 60, 1) : '–'], ['Players', row => row.players]], {sorted:2, weak:row => row.players < enoughRuns})
    element('p', 'At once: within half a second of the first heal of a use', body, {class:'key'})
  }

  /** The same skill with and without each trait. */
  function traitList(body, runs, draw) {
    const players = fighters(runs).filter(player => player.discipline), skills = skillTotals(players).filter(row => row.casts || row.healed).sort((a, b) => (b.healing + b.overheal > 0) - (a.healing + a.overheal > 0) || b.damage - a.damage)
    if (!skills.length) return element('p', 'No data', body, {class:'nothing'})
    if (!skills.some(row => `${row.discipline}|${row.name}` === chosenSkill)) chosenSkill = `${skills[0].discipline}|${skills[0].name}`
    const select = element('select', null, element('label', 'Skill ', element('div', null, body, {class:'choices'})))
    for (const [name, some] of groupBy(skills, row => row.discipline)) {
      const group = element('optgroup', null, select, {label:discipline(name)})
      for (const skill of some) element('option', readable(skill.name), group, {value:`${name}|${skill.name}`})
    }
    select.value = chosenSkill
    select.onchange = () => {
      chosenSkill = select.value
      draw()
      root.querySelector('#runs-body select')?.focus()
    }
    const [who, name] = chosenSkill.split('|'), users = players.filter(player => player.discipline === who && player.skills[name]), one = some => skillTotals(some).find(row => row.name === name)
    const rows = [...new Set(users.flatMap(player => player.traits || []))].map(trait => ({trait, yes:users.filter(player => player.traits?.includes(trait)), no:users.filter(player => !player.traits?.includes(trait))})).filter(row => row.yes.length && row.no.length)
      .map(row => ({...row, with:one(row.yes), without:one(row.no)}))
    const values = [['Damage per use', skill => share(skill.damage, skill.casts), rough], ['Cast healing per use', skill => share(skill.healing + skill.overheal, skill.healed), rough], ['Healed at once', skill => share(skill.atOnce, skill.healed), rough], ['Overheal', wastedOf, percent], ['Hits per use', skill => share(skill.hits, skill.casts), value => number(value, 1)]]
      .filter(([, value]) => rows.some(row => value(row.with) || value(row.without)))
    const compared = inner(body)
    if (!rows.length) return element('p', 'No trait that only some players had', compared, {class:'nothing'})
    table(compared, rows, [['Trait', row => row.trait, row => fileLink('traits', row.trait)], ...values.map(([column, value, text]) => [column, row => value(row.with) - value(row.without), row => `${text(value(row.without))} → ${text(value(row.with))}`]), ['Players', row => row.yes.length, row => `${row.no.length} → ${row.yes.length}`]],
      {weak:row => Math.min(row.yes.length, row.no.length) < enoughRuns, sorted:0})
    element('p', 'Without → with the trait', body, {class:'key'})
  }

  function powerList(body, runs) {
    const offers = new Map()
    for (const run of runs) for (const {power, taken, declined} of run.choices || []) {
      const row = offers.get(power) || offers.set(power, {taken:0, declined:0}).get(power)
      row.taken += taken
      row.declined += declined
    }
    const players = runs.flatMap(run => (run.players || []).map(player => ({run, powers:new Map((player.powers || '').split(',').filter(Boolean).map(power => power.split('*')).map(([id, stacks]) => [id, Number(stacks || 1)]))})))
    const rows = [...new Set([...players.flatMap(player => [...player.powers.keys()]), ...offers.keys()])].map(power => {
      const users = players.filter(player => player.powers.has(power)), others = players.filter(player => !player.powers.has(power)), offer = offers.get(power) || {taken:0, declined:0}
      return {power, users, share:share(users.length, players.length), stacks:users.length ? sum(users, user => user.powers.get(power)) / users.length : 0, won:share(users.filter(user => user.run.won).length, users.length), without:share(others.filter(user => user.run.won).length, others.length), others:others.length, offered:offer.taken + offer.declined, picked:share(offer.taken, offer.taken + offer.declined)}
    })
    table(inner(body), rows, [['Power', row => row.power, row => powerName(row.power)], measure('Players with it', rows, row => row.share, row => percent(row.share), {most:1}), ['Chosen when offered', row => row.picked, row => row.offered ? `${percent(row.picked)} of ${row.offered}` : '–'],
      ['Stacks', row => row.stacks, row => row.stacks ? number(row.stacks, 1) : '–'], ['Won with it', row => row.won, row => row.users.length ? percent(row.won) : '–'], ['Won without it', row => row.without, row => row.others ? percent(row.without) : '–'], ['Players', row => row.users.length]], {limit:30, things:'powers', weak:row => row.users.length < enoughRuns})
  }

  // -- One run

  const steps = [1000, 2000, 5000, 10000, 15000, 30000, 60000, 120000, 300000, 600000, 1200000, 1800000, 3600000]
  function ticks(length, most, from = 0) {
    const step = steps.find(step => length / step <= most) || 7200000, all = []
    for (let time = Math.ceil(from / step) * step; time <= from + length; time += step) all.push(time)
    return all
  }

  let runTab = 'Players', lowShare = .5, others = false, mapped = 'time', redraw = null
  const observer = new ResizeObserver(() => redraw?.())
  observer.observe($('run-time'))

  function single(data, id) {
    const body = $('run-body')
    redraw = null
    for (const target of ['run-about', 'run-tiles', 'run-range', 'run-time', 'run-legend', 'run-tabs', 'run-players', 'run-body']) $(target).replaceChildren()
    if (!data.dungeonrun) return void ($('run-name').textContent = 'Unknown run')
    const run = readRun(data.dungeonrun, discipline), about = run.about, all = [0, run.length]
    let range = all, seat = null, width = 0
    /** The chambers from above, as far as the server can still draw them. */
    const pictures = new Map()
    const pictureOf = chamber => {
      const number = run.chambers.indexOf(chamber)
      if (!pictures.has(number)) {
        const picture = new Image()
        picture.src = `/api/insights/chamber?${new URLSearchParams({name:id, number})}`
        pictures.set(number, picture.decode().then(() => picture, () => null))
      }
      return pictures.get(number)
    }
    const similar = data.dungeonruns.filter(other => other.id !== id && other.dungeon === about.dungeon && other.size === about.size && other.level === about.level), won = similar.filter(other => other.won)
    const compared = (rows, value, text) => rows.length >= 3 ? `Median ${text(middle(rows.map(value)))}` : ''
    $('run-name').replaceChildren(dungeonLink(about.dungeon))
    $('run-about').textContent = facts(moment(about.started), `Level ${about.level}`, about.points > 0 && `Difficulty ${about.points}`, about.week && `Week ${about.week}`, `Version ${about.version}`, `Seed ${about.seed}`)
    tiles($('run-tiles'), [['Result', about.won ? 'Won' : 'Lost', `${about.cleared} of ${about.length ?? run.chambers.length} chambers`], ['Time', clock(about.seconds * 1000), compared(about.won ? won : [], other => other.seconds, value => clock(value * 1000))],
      ['Fighting', clock((about.fought || 0) * 1000), percent(share(about.fought || 0, about.seconds))], ['Falls', number(about.falls), compared(similar, other => other.falls, rough)], ['Enemies killed', number(about.kills || 0), compared(similar, other => other.kills || 0, rough)]])

    const pages = {Players:playerPage, Damage:damagePage, 'Damage taken':takenPage, Healing:healPage, 'Low health':lowPage, Falls:fallPage, Skills:castPage, Effects:effectPage, Map:mapPage, Powers:powerPage, Log:logPage}
    const zoom = next => {
      range = next[1] - next[0] < 1000 ? all : [Math.max(0, next[0]), Math.min(run.length, next[1])]
      draw()
    }
    const same = other => Math.abs(range[0] - other[0]) < 1 && Math.abs(range[1] - other[1]) < 1
    /** A time that shows what happened around it. */
    const jump = (at, cell, text = clock(at)) => { element('button', text, cell, {type:'button', class:'time', title:'Show this part'}).onclick = () => {
      zoom([at - 12000, at + 8000])
      $('run-range').scrollIntoView({block:'start', behavior:matchMedia('(prefers-reduced-motion: reduce)').matches ? 'auto' : 'smooth'})
    } }
    const mine = seatNumber => seat === null || seat === seatNumber
    const who = (name = 'Player') => [name, row => row.player.name, (row, cell) => playerCell(row.player, cell)]

    function chips() {
      const target = $('run-range')
      target.replaceChildren()
      const add = (text, part, hint) => {
        const button = element('button', text, target, {type:'button', 'aria-pressed':String(same(part))})
        button.onclick = () => zoom(part)
        if (hint) button.title = hint
      }
      add('Whole run', all)
      for (const chamber of run.chambers) add(`${chamber.number + 1} ${kindOf(chamber.trial ? 'trial' : chamber.kind)}`, [chamber.from, chamber.until], chamber.built ? readable(chamber.built) : '')
      if (!same(all) && !run.chambers.some(chamber => same([chamber.from, chamber.until]))) element('span', `${clock(range[0])} – ${clock(range[1])}`, target, {class:'few'})
      const players = $('run-players')
      players.replaceChildren()
      for (const [name, value] of [['All players', null], ...run.players.map(player => [player.name, player.seat])]) {
        const button = element('button', null, players, {type:'button', 'aria-pressed':String(seat === value)})
        if (value !== null) element('i', null, button).style.background = colorOf(value)
        button.append(name)
        button.onclick = () => {
          seat = value
          draw()
        }
      }
    }

    function draw() {
      hideTip()
      width = $('run-time').clientWidth
      chips()
      timeline($('run-time'), run, range, seat, zoom)
      tabs($('run-tabs'), Object.keys(pages), runTab, name => {
        runTab = name
        page()
      })
      page()
    }
    function page() {
      $('run-tabs').querySelectorAll('button').forEach(button => button.setAttribute('aria-pressed', String(button.textContent === runTab)))
      // Tables that get replaced must not move the page.
      body.style.minHeight = body.offsetHeight + 'px'
      body.replaceChildren()
      pages[runTab]()
      body.style.minHeight = ''
    }

    function playerPage() {
      const rows = playerTotals(run, range).filter(row => mine(row.player.seat)), seconds = rows[0]?.seconds || 1, whole = same(all)
      const known = data.dungeonruns.filter(other => other.id !== id && other.digest).flatMap(other => other.digest.players.map(player => ({...player, value:player.damage / (other.fought || other.seconds || 1)})))
      const usualDamage = player => { const some = known.filter(other => other.discipline && other.discipline === player.discipline); return some.length >= 3 ? middle(some.map(one => one.value)) : null }
      table(inner(body), rows, [who(), measure('Damage per second', rows, row => row.damage / seconds, row => rough(row.damage / seconds)), measure('Taken per second', rows, row => row.taken / seconds, row => rough(row.taken / seconds)), measure('Healing per second', rows, row => row.healing / seconds, row => rough(row.healing / seconds)),
        ['Kills', row => row.kills], ['Falls', row => row.falls], ['Revived others', row => row.revived]])
      table(block('All values', body, true), rows, [['Player', row => row.player.name, row => row.player.name], ['Discipline', row => row.player.discipline || '', row => row.player.discipline ? discipline(row.player.discipline) : '–'], ['Level', row => row.player.level || 0], ['Health', row => row.player.health, row => rough(row.player.health)],
        ['Damage', row => row.damage, row => rough(row.damage)], ...whole ? [['Usual per second', row => usualDamage(row.player) || 0, row => usualDamage(row.player) ? rough(usualDamage(row.player)) : '–']] : [], ['Critical', row => row.criticals, row => percent(row.criticals)], ['Highest hit', row => row.biggest, row => rough(row.biggest)], ['Taken', row => row.taken, row => rough(row.taken)],
        ['Dodged', row => row.dodged], ['Healed', row => row.healing, row => rough(row.healing)], ['Overheal', row => 1 - share(row.healing, row.raw), row => row.raw ? percent(1 - row.healing / row.raw) : '–'], ['Healing received', row => row.received, row => rough(row.received)], ['Skills used', row => row.casts]], {sorted:4})
      const builds = part('Builds', body)
      for (const {player} of rows) {
        const box = element('details', null, builds, {class:'build'})
        playerCell(player, element('summary', null, box))
        const list = element('dl', null, box), add = (name, values) => {
          if (!values.length) return
          element('dt', name, list)
          const line = element('dd', null, list)
          values.forEach((value, index) => line.append(index ? ', ' : '', value))
        }
        add('Discipline', player.discipline ? [fileLink('disciplines', player.discipline, discipline(player.discipline))] : [])
        add('Skills', player.skills.map(skill => skillLink(skill)))
        add('Traits', player.traits.map(trait => fileLink('traits', trait)))
        add('Powers', player.powers.map(powerText))
        add('Items', Object.values(player.items).filter(item => item?.id).map(item => { const line = element('span', null, null); line.append(fileLink('items', item.id, readable(item.id.replace(/^erethon:/, ''))), ` (${facts(item.level && `level ${item.level}`, item.rarity && item.rarity.toLowerCase(), ...(item.upgrades || []).map(readable))})`); return line }))
      }
    }

    function damagePage() {
      const rows = damageBySkill(run, range, seat).filter(row => row.tried), whole = sum(rows, row => row.damage), seconds = fought(run, range)
      table(inner(body), rows, [['Skill', row => row.skill, row => skillLink(row.skill)], who(), measure('Damage', rows, row => row.damage, row => rough(row.damage)), ['Share', row => share(row.damage, whole), row => percent(share(row.damage, whole))], ['Per second', row => row.damage / seconds, row => rough(row.damage / seconds)],
        ['Per use', row => share(row.damage, row.casts), row => row.casts ? rough(row.damage / row.casts) : '–'], ['Per hit', row => share(row.damage, row.hits), row => rough(share(row.damage, row.hits))], ['Critical', row => row.criticals, row => percent(row.criticals)], ['Lost hits', row => share(row.lost, row.tried), row => row.lost ? percent(row.lost / row.tried) : '–'], ['Kills', row => row.kills]], {sorted:2, limit:15, things:'skills'})
      element('p', 'Lost hits: the enemy was hit a moment before', body, {class:'key'})
      const enemies = damageByEnemy(run, range, seat)
      table(block('By enemy', body), enemies, [['Enemy', row => row.enemy, row => enemyLink(row.enemy)], measure('Damage', enemies, row => row.damage, row => rough(row.damage)), ['Hits', row => row.hits], ['Killed', row => row.kills], ['First hit', row => row.first, (row, cell) => jump(row.first, cell)], ['Last hit', row => row.last, (row, cell) => jump(row.last, cell)]])
    }

    function takenPage() {
      const rows = attacks(run, range, seat), whole = sum(rows, row => row.damage)
      table(inner(body), rows, [...attackColumns, measure('Damage', rows, row => row.damage, row => rough(row.damage)), ['Share', row => share(row.damage, whole), row => percent(share(row.damage, whole))], ['Hits', row => row.hits], ['Per hit', row => share(row.damage, row.hits), row => rough(share(row.damage, row.hits))], ['Highest', row => row.most, row => rough(row.most)],
        ['Dodged', row => share(row.dodged, row.tried), row => percent(share(row.dodged, row.tried))], ['Absorbed', row => row.absorbed], ['Reduced', row => share(row.resisted, row.resisted + row.damage), row => percent(share(row.resisted, row.resisted + row.damage))], ['Falls', row => row.falls]], {sorted:2, limit:20, things:'attacks'})
      const biggest = inside(run.hits, range).filter(hit => hit.target !== null && hit.attacker === null && hit.applied && mine(hit.target)).map(hit => ({...hit, player:run.players[hit.target], attack:hit.enemy ? hit.source : hit.cause}))
      table(block('Highest hits', body), biggest.sort((a, b) => b.applied - a.applied).slice(0, 30), [['Time', row => row.at, (row, cell) => jump(row.at, cell)], who(), ...attackColumns, ['Damage', row => row.applied, row => rough(row.applied)], ['Of full health', row => row.applied / row.player.health, row => percent(row.applied / row.player.health)], ['Health left', row => row.health, row => rough(row.health || 0)]], {sorted:4, limit:8, things:'hits'})
    }

    function healPage() {
      const rows = healing(run, range, seat), raw = sum(rows, row => row.raw), healed = sum(rows, row => row.healed)
      tiles(element('div', null, body, {class:'tiles'}), [['Healing cast', rough(raw)], ['Healed', rough(healed), raw ? percent(healed / raw) : ''], ['Overheal', rough(raw - healed), raw ? percent(1 - healed / raw) : ''], ['On themselves', rough(sum(rows, row => row.self)), healed ? percent(sum(rows, row => row.self) / healed) : '']])
      table(inner(body), rows, [['Skill', row => row.skill, row => skillLink(row.skill)], who('Healer'), measure('Healed', rows, row => row.healed, row => rough(row.healed)), ['Overheal', row => 1 - share(row.healed, row.raw), row => percent(1 - share(row.healed, row.raw))], ['On themselves', row => share(row.self, row.healed), row => percent(share(row.self, row.healed))],
        ['Cast per use', row => row.perCast, row => row.casts ? rough(row.perCast) : '–'], ['At once', row => row.atOnce, row => row.casts ? rough(row.atOnce) : '–'], ['Lasts', row => row.lasting, row => row.lasting ? number(row.lasting, 1) + ' s' : '–'], ['Uses', row => row.casts]], {sorted:2})
      element('p', 'Per use: medians. At once: within half a second of the first heal', body, {class:'key'})
      const pairs = healingBetween(run, range), most = Math.max(1, ...pairs.flat().map(pair => pair.healed)), made = element('table', null, element('div', null, part('Who heals whom', body), {class:'table grid'})), head = element('tr', null, element('thead', null, made))
      element('th', 'Healer', head)
      for (const player of run.players) element('th', player.name, head)
      const lines = element('tbody', null, made)
      run.players.forEach((healer, index) => {
        if (!mine(index) || !pairs[index].some(pair => pair.raw)) return
        const line = element('tr', null, lines)
        playerCell(healer, element('th', null, line, {scope:'row'}))
        pairs[index].forEach((pair, target) => {
          const cell = element('td', pair.raw ? rough(pair.healed) : '–', line, {class:pair.raw ? '' : 'nothing'})
          if (!pair.raw) return
          cell.style.background = `color-mix(in srgb, var(--good2) ${Math.round(pair.healed / most * 100)}%, var(--good1))`
          element('small', `${percent(1 - pair.healed / pair.raw)} over`, cell)
          explain(cell, `${healer.name} → ${run.players[target].name}\nCast ${rough(pair.raw)}\nHealed ${rough(pair.healed)}`)
        })
      })
    }

    function lowPage() {
      const form = element('div', null, body, {class:'choices'}), select = element('select', null, element('label', 'Below ', form)), check = element('label', null, form, {class:'check'}), box = element('input', null, check, {type:'checkbox'})
      for (const value of [.25, .35, .5, .75]) element('option', percent(value) + ' health', select, {value})
      select.value = lowShare
      check.append('Only heals from others')
      box.checked = others
      select.onchange = () => { lowShare = Number(select.value); page(); body.querySelector('select').focus() }
      box.onchange = () => { others = box.checked; page(); body.querySelector('input').focus() }
      const rows = lowMoments(run, range, lowShare, others).filter(row => mine(row.player.seat)), healed = rows.filter(row => row.wait !== null), waits = healed.map(row => row.wait)
      tiles(element('div', null, body, {class:'tiles'}), [['Times low', number(rows.length)], ['Median wait for a heal', waits.length ? wait(middle(waits)) : '–'], ['Healed within 2 s', number(waits.filter(time => time <= 2000).length), rows.length ? percent(waits.filter(time => time <= 2000).length / rows.length) : ''],
        ['Fell without a heal', number(rows.filter(row => row.end === 'fell').length), rows.length ? percent(rows.filter(row => row.end === 'fell').length / rows.length) : '']])
      waitChart(element('div', null, body, {class:'plot'}), rows, run)
      table(inner(body), rows, [['Time', row => -row.at, (row, cell) => jump(row.at, cell)], who(), ['Health', row => row.health, row => `${rough(row.health)} (${percent(row.health / row.player.health)})`], ['Lowest', row => row.lowest, row => rough(row.lowest)], ['Hit by', row => row.hit.enemy || '', row => row.hit.enemy ? facts(readable(row.hit.enemy), readable(row.hit.source)) : title(readable(row.hit.cause || 'unknown'))],
        ['Next heal', row => row.wait ?? 1e9, row => row.wait !== null ? wait(row.wait) : row.end === 'fell' ? `Fell after ${wait(row.until - row.at)}` : 'None'], ['Healed by', row => row.heal?.source || '', row => row.heal ? facts(row.heal.healer === null ? 'Other' : run.players[row.heal.healer].name, readable(row.heal.source), rough(row.heal.applied)) : '–']], {sorted:0, limit:20, things:'moments'})
      const people = run.players.filter(player => mine(player.seat)).map(player => ({player, rows:rows.filter(row => row.player === player)})).filter(row => row.rows.length)
      if (people.length > 1) table(block('By player', body), people, [who(), ['Times low', row => row.rows.length], ['Median wait', row => middle(row.rows.filter(one => one.wait !== null).map(one => one.wait)), row => row.rows.some(one => one.wait !== null) ? wait(middle(row.rows.filter(one => one.wait !== null).map(one => one.wait))) : '–'], ['Fell without a heal', row => row.rows.filter(one => one.end === 'fell').length]])
    }

    function fallPage() {
      const rows = falls(run, range).filter(row => mine(row.player.seat))
      if (!rows.length) return element('p', 'No falls', body, {class:'nothing'})
      for (const row of rows) {
        const box = element('div', null, body, {class:'fall'}), head = element('h3', null, box)
        jump(row.at, head)
        playerCell(row.player, head)
        element('p', facts(row.hit ? row.hit.enemy ? `${readable(row.hit.enemy)}, ${readable(row.hit.source)}` : title(readable(row.hit.cause || 'unknown')) : 'Unknown cause', row.down !== null && `down for ${duration(row.down)}`, row.by !== null && `revived by ${run.players[row.by].name}`), box, {class:'basis'})
        const list = element('ol', null, box, {class:'recap'})
        for (const point of row.recap) {
          const line = element('li', null, list), left = element('span', null, line, {class:'track', 'aria-hidden':'true'})
          element('i', null, left).style.width = share(point.health, row.player.health) * 100 + '%'
          line.prepend(element('span', number((point.at - row.at) / 1000, 1).replace("-0", "0").replace("-", "−") + " s", null), element('b', `${point.change < 0 ? '−' : '+'}${rough(Math.abs(point.change))}`, null, {class:point.change < 0 ? 'bad' : 'good'}),
            element('span', point.hit ? point.hit.enemy ? `${readable(point.hit.enemy)}, ${readable(point.hit.source)}` : title(readable(point.hit.cause || 'unknown')) : `${point.heal.healer === null ? 'Other' : run.players[point.heal.healer].name}, ${readable(point.heal.source)}`, null))
          element('span', rough(point.health), line)
        }
      }
    }

    function castPage() {
      castLanes(element('div', null, body, {class:'plot'}), run, range, seat)
      const rows = castsBySkill(run, range, seat), seconds = fought(run, range), found = [...new Set(rows.flatMap(row => Object.keys(row.failed)))]
      table(inner(body), rows, [['Skill', row => row.skill, row => skillLink(row.skill)], who(), measure('Uses', rows, row => row.casts, row => number(row.casts)), ['Per minute', row => row.casts / seconds * 60, row => number(row.casts / seconds * 60, 1)], ...found.map(reason => [failures[reason] || title(readable(reason.toLowerCase())), row => row.failed[reason] || 0, row => row.failed[reason] ? number(row.failed[reason]) : '–'])], {sorted:2, limit:20, things:'skills'})
    }

    function effectPage() {
      const rows = effectsByName(run, range), columns = [['Effect', row => row.effect, row => fileLink('effects', row.effect)], ['Times', row => row.times], ['Median length', row => row.lasted, row => number(row.lasted, 1) + ' s'], ['Highest stacks', row => row.stacks], ['From', row => row.from[0] || '', row => row.from.slice(0, 4).map(readable).join(', ') + (row.from.length > 4 ? ` +${row.from.length - 4}` : '') || '–']]
      const people = run.players.filter(player => mine(player.seat))
      table(block('On players', body), rows.filter(row => row.onPlayers && people.some(player => row.uptime[player.seat])), [...columns, ...people.map(player => [player.name, row => row.uptime[player.seat], row => row.uptime[player.seat] ? percent(row.uptime[player.seat]) : '–'])])
      element('p', 'Share of the time with the effect', body, {class:'key'})
      table(block('On enemies', body), rows.filter(row => !row.onPlayers && (seat === null || row.from.includes(run.players[seat].name))), columns)
    }

    function mapPage() {
      const form = element('div', null, body, {class:'tabs'}), layers = element('div', null, form, {role:'group', 'aria-label':'Show'})
      for (const [name, value] of [['Time spent', 'time'], ['Damage taken', 'taken']]) element('button', name, layers, {type:'button', 'aria-pressed':String(mapped === value)}).onclick = () => { mapped = value; page() }
      const shown = run.chambers.filter(chamber => chamber.x !== undefined && chamber.from < range[1] && chamber.until > range[0]), grids = shown.map(chamber => presence(run, chamber, range, seat, mapped))
      // A single spot where everyone waited must not make everything else dark.
      const values = grids.flatMap(grid => [...grid.cells].filter(value => value > .01)).sort((a, b) => a - b), most = values[Math.floor(values.length * .985)] || 1
      const plots = element('div', null, body, {class:'plots'}), amount = value => mapped === 'time' ? wait(value * 1000) : `${rough(value)} damage`
      shown.forEach((chamber, index) => {
        const figure = element('figure', null, plots), {width, depth, cells} = grids[index], scale = Math.max(4, Math.ceil(480 / width)), canvas = element('canvas', null, figure, {width:width * scale, height:depth * scale, role:'img', 'aria-label':`Map of chamber ${chamber.number + 1}`}), paint = canvas.getContext('2d')
        const small = document.createElement('canvas'), pixels = new ImageData(width, depth)
        cells.forEach((value, cell) => {
          if (value < most * .01) return
          const strength = Math.min(1, value / most) ** .6 * (heat.length - 1), low = Math.min(heat.length - 2, Math.floor(strength)), rest = strength - low
          for (let part = 0; part < 3; part++) pixels.data[cell * 4 + part] = heat[low][part] + (heat[low + 1][part] - heat[low][part]) * rest
          pixels.data[cell * 4 + 3] = Math.min(255, 90 + strength * 160)
        })
        small.width = width
        small.height = depth
        small.getContext('2d').putImageData(pixels, 0, 0)
        const dead = inside(run.deaths, [Math.max(range[0], chamber.from), Math.min(range[1], chamber.until)]).filter(death => mine(death.player)).map(death => ({...death, left:(death.x - chamber.x) * scale, top:(death.z - chamber.z) * scale}))
        const show = picture => {
          paint.clearRect(0, 0, canvas.width, canvas.height)
          if (picture) {
            paint.imageSmoothingEnabled = false
            // Many floors have the colors of the heat themselves.
            paint.filter = 'grayscale(.65) brightness(.6)'
            paint.drawImage(picture, 0, 0, canvas.width, canvas.height)
            paint.filter = 'none'
          }
          paint.imageSmoothingEnabled = true
          // The ground has to stay visible below the colors.
          paint.globalAlpha = picture ? .8 : 1
          paint.drawImage(small, 0, 0, canvas.width, canvas.height)
          paint.globalAlpha = 1
          for (const [color, thick] of [['#151413', 7], ['#fff', 3]]) for (const {left, top} of dead) {
            Object.assign(paint, {strokeStyle:color, lineWidth:thick, lineCap:'round'})
            paint.beginPath()
            for (const [dx, dy] of [[1, 1], [1, -1]]) { paint.moveTo(left - dx * 6, top - dy * 6); paint.lineTo(left + dx * 6, top + dy * 6) }
            paint.stroke()
          }
        }
        show(null)
        pictureOf(chamber).then(picture => picture && show(picture))
        canvas.onpointermove = event => {
          const place = canvas.getBoundingClientRect(), x = Math.floor((event.clientX - place.left) / place.width * width), z = Math.floor((event.clientY - place.top) / place.height * depth), near = dead.filter(death => Math.hypot(death.x - chamber.x - x, death.z - chamber.z - z) < 2)
          showTip(event, [amount(cells[z * width + x] || 0), `${x}, ${z}`, ...near.map(death => `${run.players[death.player].name} fell at ${clock(death.at)}`)].join('\n'))
        }
        canvas.onpointerleave = hideTip
        const caption = element('figcaption', null, figure)
        element('strong', `${chamber.number + 1} ${kindOf(chamber.trial ? 'trial' : chamber.kind)}`, caption)
        if (chamber.built) caption.append(' ', fileLink('chambers', chamber.built))
      })
      if (!shown.length) return element('p', 'No data', plots, {class:'nothing'})
      const scale = element('div', null, body, {class:'scale'})
      element('span', 'Low', scale)
      element('i', null, scale)
      element('span', `${amount(most)} per block`, scale)
      element('span', '✕ Fall', scale)
    }

    function powerPage() {
      const rows = inside(run.moments, range).filter(one => one.kind === 'power' && one.player !== null && mine(one.player)).map(one => ({...one, player:run.players[one.player]}))
      table(inner(body), rows, [['Time', row => -row.at, (row, cell) => jump(row.at, cell)], who(), ['Chamber', row => row.chamber + 1], ['Power', row => row.details.power, row => facts(powerName(row.details.power), row.details.stacks > 1 && `${row.details.stacks} stacks`)], ['Declined', row => row.details.declined?.length || 0, row => row.details.declined?.map(powerName).join(', ') || '–'],
        ['Unlocked', row => row.details.unlocked?.length || 0, row => row.details.unlocked?.map(powerName).join(', ') || '–']], {sorted:0, limit:40, things:'choices'})
    }

    function logPage() {
      const texts = {
        chamber:one => facts(`Chamber ${one.chamber + 1}, ${kindOf(one.details.kind).toLowerCase()}`, one.details.built && readable(one.details.built), one.details.trial && readable(one.details.trial), one.details.twist && readable(one.details.twist), one.details.enemies && readable(one.details.enemies).replace(/:/g, ' ').replace(/,/g, ', ')),
        clear:one => `Cleared in ${duration(one.details.seconds)}`, fall:() => 'Fell', revive:one => one.by !== null ? `Revived by ${run.players[one.by].name}` : 'Revived', wipe:one => facts('Everyone fell', one.details.threads !== undefined && `${one.details.threads} threads left`), restart:() => 'Chamber started again',
        power:one => `Chose ${powerName(one.details.power)}`, buy:one => facts(`Bought ${readable(one.details.ware || '')}`, one.details.price !== undefined && `price ${one.details.price}`), leave:() => 'Left', disconnect:() => 'Lost connection', reconnect:() => 'Came back'
      }
      const rows = inside(run.moments, range).filter(one => seat === null || one.player === null || one.player === seat)
      table(inner(body), rows, [['Time', row => -row.at, (row, cell) => jump(row.at, cell)], ['Player', row => row.player === null ? '' : run.players[row.player].name, (row, cell) => row.player === null ? '–' : playerCell(run.players[row.player], cell)], ['What happened', row => row.kind, row => texts[row.kind]?.(row) || title(row.kind)]], {sorted:0, limit:60, things:'entries'})
    }

    const legend = $('run-legend')
    for (const player of run.players) playerCell(player, legend)
    for (const [look, name] of [['cross', '✕ Fall'], ['', 'Drag to select a part']]) element('span', name, legend, {class:look})
    draw()
    redraw = () => { if (Math.abs($('run-time').clientWidth - width) > 4 && $('run-time').clientWidth) draw() }
  }
  const powerText = power => { const [id, stacks] = power.split('*'); return powerName(id) + (stacks ? ` ×${stacks}` : '') }

  /** Everything over the same time: chambers, damage and healing of each player, bosses and the health of everyone. */
  function timeline(target, run, range, seat, zoom) {
    target.replaceChildren()
    const width = target.clientWidth, left = 76, right = 8, [from, until] = range, length = until - from, inner = width - left - right, x = at => left + (at - from) / length * inner
    const shown = run.players.filter(player => seat === null || player.seat === seat), charts = [['damage', 'Damage per second', 84], ['taken', 'Damage taken per second', 64], ['healing', 'Healing per second', 64]].map(([kind, name, height]) => ({name, height, ...perSecond(run, kind, range)}))
    const bosses = run.bosses.filter(boss => boss.lives.some(life => life[0][0] <= until && life.at(-1)[0] >= from)), lane = 34, tracks = []
    // Everything a boss calls in gets a small row of its own below it.
    const strongest = highest(bosses, boss => boss.most), bossHeight = boss => boss.most >= strongest / 2 ? 60 : 24
    const height = 30 + sum(charts, chart => chart.height + 26) + (bosses.length ? 18 + sum(bosses, boss => bossHeight(boss) + 8) : 0) + 22 + shown.length * lane + 24, svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, height, role:'img', 'aria-label':'Course of the run'})
    const clip = element('clipPath', null, element('defs', null, svg), {id:'run-clip'})
    element('rect', null, clip, {x:left, y:0, width:inner, height})
    const chambers = element('g', null, svg), drawn = element('g', null, svg, {'clip-path':'url(#run-clip)'}), labels = element('g', null, svg)
    run.chambers.filter(chamber => chamber.from < until && chamber.until > from).forEach(chamber => {
      const start = Math.max(left, x(chamber.from)), end = Math.min(width - right, x(chamber.until)), text = `${chamber.number + 1} ${kindOf(chamber.trial ? 'trial' : chamber.kind)}`
      const box = element('rect', null, chambers, {class:'chamber', x:start + 1, y:0, width:Math.max(1, end - start - 2), height:20, rx:3})
      box.onclick = () => zoom([chamber.from, chamber.until])
      explain(box, facts(text, chamber.built && readable(chamber.built)) + `\n${facts(chamber.seconds !== null && `Cleared in ${duration(chamber.seconds)}`, chamber.expected && `expected ${duration(chamber.expected)}`)}`)
      if (end - start > 22) element('text', end - start > text.length * 7 + 8 ? text : chamber.number + 1, chambers, {class:'name', x:start + 6, y:14})
      if (start > left) element('line', null, drawn, {class:'grid', x1:start, x2:start, y1:22, y2:height - 24})
    })
    let top = 30
    const path = (points, place) => points.map((point, index) => (index ? 'L' : 'M') + place(point, index).map(value => value.toFixed(1)).join(' ')).join('')
    for (const chart of charts) {
      const most = Math.max(1, ...shown.flatMap(player => chart.values[player.seat])), base = top + 16 + chart.height, y = value => base - value / most * chart.height
      element('text', chart.name, labels, {class:'name', x:left, y:top + 10})
      for (const value of [0, most]) {
        element('line', null, drawn, {class:'grid', x1:left, x2:width, y1:y(value), y2:y(value)})
        element('text', rough(value), labels, {x:left - 8, y:y(value) + 4, 'text-anchor':'end'})
      }
      for (const player of shown) element('path', null, drawn, {class:'line', stroke:colorOf(player.seat), d:path(chart.values[player.seat], (value, index) => [x(from + (index + .5) * chart.step), y(value)])})
      tracks.push({top, bottom:base + 10, text:at => [chart.name, ...shown.map(player => `${player.name} ${rough(chart.values[player.seat][Math.min(chart.values[player.seat].length - 1, Math.floor((at - from) / chart.step))])}`)]})
      top = base + 10
    }
    const latest = (points, at) => points.findLast(point => (Array.isArray(point) ? point[0] : point.at) <= at)
    if (bosses.length) {
      const first = top
      element('text', 'Boss health', labels, {class:'name', x:left, y:top + 10})
      top += 16
      for (const boss of bosses) {
        const tall = bossHeight(boss), base = top + tall, y = value => base - value * tall, starts = Math.max(left, x(boss.lives[0][0][0])), name = readable(boss.name)
        for (const value of [0, 1]) {
          element('line', null, drawn, {class:'grid', x1:left, x2:width, y1:y(value), y2:y(value)})
          if (tall === 60) element('text', percent(value), labels, {x:left - 8, y:y(value) + 4, 'text-anchor':'end'})
        }
        for (const life of boss.lives) element('path', null, drawn, {class:'line boss', d:path([[life[0][0], boss.most], ...life], ([at, health]) => [x(at), y(health / boss.most)])})
        // Next to the start of its line, where nothing is drawn yet.
        const before = starts - left > name.length * 7 + 12
        element('text', name, labels, {x:before ? starts - 6 : starts + 6, y:base - 6, 'text-anchor':before ? 'end' : 'start'})
        top = base + 8
      }
      tracks.push({top:first, bottom:top + 2, text:at => ['Boss health', ...bosses.flatMap(boss => {
        const life = boss.lives.find(life => at >= life[0][0] && at <= life.at(-1)[0] + 1000)
        if (!life) return []
        const health = latest(life, at)[1]
        return `${readable(boss.name)} ${percent(health / boss.most)} (${rough(health)})`
      })]})
      top += 2
    }
    element('text', 'Health', labels, {class:'name', x:left, y:top + 10})
    const first = top + 18
    shown.forEach((player, index) => {
      const base = first + (index + 1) * lane - 4, tall = lane - 8, y = value => base - Math.min(1, value / player.health) * tall, points = run.health[player.seat], some = points.filter(point => point.at >= from && point.at <= until), before = latest(points, from) || points[0]
      let d = `M${x(from)} ${y(before.health).toFixed(1)}`
      for (const point of some) d += `H${x(point.at).toFixed(1)}V${y(point.health).toFixed(1)}`
      d += `H${x(until)}`
      element('path', null, drawn, {class:'area', fill:colorOf(player.seat), d:`${d}V${base}H${x(from)}Z`})
      element('path', null, drawn, {class:'line thin', stroke:colorOf(player.seat), d})
      element('line', null, drawn, {class:'grid', x1:left, x2:width, y1:base, y2:base})
      element('text', player.name.length > 10 ? player.name.slice(0, 9) + '…' : player.name, labels, {x:left - 8, y:base - 8, 'text-anchor':'end'})
      for (const fall of run.moments.filter(one => one.kind === 'fall' && one.player === player.seat && one.at >= from && one.at <= until)) element('path', null, drawn, {class:'fell', d:`M${x(fall.at) - 4} ${base - 14}l8 8m0 -8l-8 8`})
    })
    top = first + shown.length * lane
    tracks.push({top:first - 18, bottom:height, text:at => ['Health', ...shown.map(player => { const point = latest(run.health[player.seat], at); return `${player.name} ${rough(point.health)} (${percent(point.health / player.health)})` })]})
    for (const time of ticks(length, Math.max(3, Math.floor(inner / 80)), from)) element('text', clock(time), labels, {x:x(time), y:height - 4, 'text-anchor':time === from ? 'start' : x(time) > width - 24 ? 'end' : 'middle'})

    const chosen = element('rect', null, svg, {class:'chosen', y:22, height:height - 46, width:0}), cross = element('line', null, svg, {class:'cross', y1:22, y2:height - 24, visibility:'hidden'}), area = element('rect', null, svg, {class:'reach', x:left, y:24, width:inner, height:height - 46})
    let start = null
    const time = event => { const box = svg.getBoundingClientRect(); return Math.max(from, Math.min(until, from + ((event.clientX - box.left) * width / box.width - left) / inner * length)) }
    area.onpointerdown = event => {
      start = time(event)
      area.setPointerCapture(event.pointerId)
    }
    area.onpointermove = event => {
      const at = time(event), y = (event.clientY - svg.getBoundingClientRect().top) * height / svg.getBoundingClientRect().height, track = tracks.find(track => y >= track.top && y < track.bottom)
      for (const [name, value] of [['x1', x(at)], ['x2', x(at)], ['visibility', 'visible']]) cross.setAttribute(name, value)
      if (start !== null) {
        chosen.setAttribute('x', x(Math.min(start, at)))
        chosen.setAttribute('width', Math.abs(x(at) - x(start)))
        return showTip(event, `${clock(Math.min(start, at))} – ${clock(Math.max(start, at))}`)
      }
      showTip(event, [clock(at), ...track?.text(at) || []].join('\n'))
    }
    area.onpointerup = event => {
      const at = time(event), began = start
      start = null
      if (began !== null && Math.abs(x(at) - x(began)) > 6) zoom([Math.min(began, at), Math.max(began, at)])
      else chosen.setAttribute('width', 0)
    }
    area.onpointercancel = () => {
      start = null
      chosen.setAttribute('width', 0)
    }
    area.onpointerleave = () => {
      hideTip()
      cross.setAttribute('visibility', 'hidden')
    }
  }

  /** How long each player waited for a heal. Longer than the axis counts as its last bar. */
  function waitChart(target, rows, run) {
    const edges = [0, 1, 2, 3, 4, 5, 7, 10, 15], names = edges.map((edge, index) => index < edges.length - 1 ? `${edge}–${edges[index + 1]} s` : `${edge}+ s`).concat('Fell', 'None')
    const counts = names.map(() => [])
    for (const row of rows) counts[row.wait !== null ? edges.findLastIndex(edge => row.wait / 1000 >= edge) : row.end === 'fell' ? edges.length : edges.length + 1].push(row)
    if (!rows.length) return
    element('h3', 'Wait for the next heal', target)
    const width = target.clientWidth, height = 150, most = highest(counts, some => some.length), slot = width / names.length, svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, height, role:'img', 'aria-label':'Wait for the next heal'}), y = value => height - 22 - value / most * (height - 46)
    counts.forEach((some, index) => {
      if (some.length) {
        element('rect', null, svg, {class:index === edges.length ? 'bar fallen' : index > edges.length ? 'bar none' : 'bar', x:index * slot + 2, y:y(some.length), width:slot - 4, height:height - 22 - y(some.length), rx:3})
        element('text', some.length, svg, {class:'name', x:(index + .5) * slot, y:y(some.length) - 6, 'text-anchor':'middle'})
        explain(element('rect', null, svg, {class:'reach', x:index * slot, y:0, width:slot, height}), [names[index], ...run.players.map(player => [player.name, some.filter(row => row.player === player).length]).filter(([, amount]) => amount).map(([name, amount]) => `${name} ${amount}`)].join('\n'))
      }
      element('text', names[index], svg, {x:(index + .5) * slot, y:height - 5, 'text-anchor':'middle'})
    })
    element('line', null, svg, {class:'grid', x1:0, x2:width, y1:height - 22, y2:height - 22})
  }

  /** Every use of a skill as a line, one lane per skill. */
  function castLanes(target, run, range, seat) {
    const [from, until] = range, width = target.clientWidth, left = 150, lane = 20, casts = inside(run.casts, range).filter(cast => cast.outcome === 'CAST' && (seat === null || cast.player === seat))
    const lanes = run.players.flatMap(player => [...new Set(casts.filter(cast => cast.player === player.seat).map(cast => cast.spell))].sort().map((spell, index) => ({player, spell, first:!index})))
    if (!lanes.length) return
    const height = lanes.length * lane + 24, x = at => left + (at - from) / (until - from) * (width - left - 4), svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, height, role:'img', 'aria-label':'Uses of skills over time'})
    lanes.forEach(({player, spell, first}, index) => {
      const top = index * lane, mine = casts.filter(cast => cast.player === player.seat && cast.spell === spell)
      element('line', null, svg, {class:'grid', x1:first ? 0 : left, x2:width, y1:top, y2:top})
      element('rect', null, svg, {x:0, y:top + 6, width:4, height:lane - 11, rx:2, fill:colorOf(player.seat)})
      element('text', readable(spell), svg, {class:'name', x:12, y:top + 14})
      element('path', null, svg, {class:'line', stroke:colorOf(player.seat), d:mine.map(cast => `M${x(cast.at).toFixed(1)} ${top + 4}v${lane - 8}`).join('')})
      const area = element('rect', null, svg, {class:'reach', x:0, y:top, width, height:lane})
      area.onpointermove = event => {
        const box = svg.getBoundingClientRect(), place = (event.clientX - box.left) * width / box.width, near = mine.reduce((best, cast) => Math.abs(x(cast.at) - place) < Math.abs(x(best.at) - place) ? cast : best, mine[0])
        showTip(event, facts(player.name, readable(spell)) + (Math.abs(x(near.at) - place) < 12 ? `\n${clock(near.at)}` : `\n${count(mine.length, 'use')}`))
      }
      area.onpointerleave = hideTip
    })
    for (const time of ticks(until - from, Math.max(3, Math.floor((width - left) / 80)), from)) element('text', clock(time), svg, {x:x(time), y:height - 5, 'text-anchor':time === from ? 'start' : x(time) > width - 24 ? 'end' : 'middle'})
  }

  return {overview, single, close:() => observer.disconnect()}
}
