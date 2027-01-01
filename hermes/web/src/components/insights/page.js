import { HeatMap } from './heatmap.js'
import { dungeonPages, dungeonsMarkup } from './runs.js'

const markup = `<nav aria-label="Views"><a href="#overview">Overview</a><a href="#skills">Skills</a><a href="#disciplines">Disciplines</a><a href="#enemies">Enemies</a><a href="#quests">Quests</a><a href="#events">Events</a><a href="#dungeons">Dungeons</a><a href="#economy">Economy</a><a href="#players">Players</a><a href="#map">Map</a><a href="#versions">Versions</a></nav>
<form id="filter" autocomplete="off">
  <label>Period <select name="days"><option value="1">Last 24 hours<option value="7" selected>Last 7 days<option value="14">Last 14 days<option value="30" hidden disabled>Last 30 days<option value="90" hidden disabled>Last 90 days</select></label>
  <label>Where <select name="context"><option value="">Everywhere<option value="PVE">Open world<option value="PVP">Open PvP<option value="ARENA">Arena<option value="DUNGEON">Dungeons</select></label>
  <label>Version <select name="version"><option value="">All versions</select></label>
  <label class="check" title="Includes creative mode"><input type="checkbox" name="marked" value="1"> <span>Team and bots <span id="hidden"></span></span></label>
</form>
<p id="note" class="note" hidden></p>
<div class="views">
  <div id="problem" class="message" role="alert" hidden><h2></h2><p></p><button type="button">Try again</button></div>
  <div id="empty" class="message" hidden><h2></h2><p></p><button type="button">All data</button></div>
  <p id="loading" role="status" hidden>Loading…</p>

  <section data-view="overview" hidden>
    <h2 tabindex="-1">Outliers</h2>
    <ul id="findings"></ul>
    <p class="key"><i></i> Median</p>
    <p id="basis" class="basis"></p>
  </section>

  <section data-view="skills" hidden>
    <h2 tabindex="-1">Skills</h2>
    <div id="scatter" class="plot"></div>
    <div id="skills" class="table"></div>
    <p id="skills-key" class="key"><i></i> Median</p>
    <details><summary>All values</summary><div id="skills-all" class="table wide"></div></details>
  </section>

  <section data-view="skill" hidden>
    <a class="back" href="#skills">All skills</a>
    <h2 id="skill-name" tabindex="-1"></h2>
    <div id="skill-body"></div>
  </section>

  <section data-view="disciplines" hidden>
    <h2 tabindex="-1">Disciplines</h2>
    <div id="disciplines" class="table"></div>
    <p id="disciplines-key" class="key"><i></i> Median</p>
    <details><summary>All values</summary><div id="disciplines-all" class="table wide"></div></details>
    <div class="part">
      <h3>Matchups</h3>
      <div id="duels" class="table"></div>
      <details id="duels-more"><summary>All values</summary><div id="duels-all" class="table wide"></div></details>
    </div>
    <div class="part">
      <h3>Dodges</h3>
      <div id="dodges" class="table"></div>
      <p class="key">In fights. Left an area: stood in a marked area that was about to hit, and no hit was avoided</p>
    </div>
  </section>

  <section data-view="enemies" hidden>
    <h2 tabindex="-1">Enemies</h2>
    <div id="enemies" class="table"></div>
    <details><summary>All values</summary><div id="enemies-all" class="table wide"></div></details>
    <details><summary>By discipline</summary><div id="hunts-all" class="table wide"></div></details>
  </section>

  <section data-view="enemy" hidden>
    <a class="back" href="#enemies">All enemies</a>
    <h2 id="enemy-name" tabindex="-1"></h2>
    <p id="enemy-stats" class="lead"></p>
    <div id="enemy" class="table"></div>
    <details id="enemy-more"><summary>All values</summary><div id="enemy-all" class="table wide"></div></details>
    <div class="part" id="enemy-attacks-part"><h3>Attacks</h3><div id="enemy-attacks" class="table"></div><p class="key">Per hit: share of the full health, after armor</p></div>
    <div class="part" id="enemy-tries-part"><h3>Tries</h3><div id="enemy-tries" class="table"></div></div>
    <div class="part" id="enemy-phases-part"><h3>Phases</h3><div id="enemy-phases" class="table"></div></div>
    <div class="part" id="enemy-scenes-part"><h3>Can be stopped</h3><div id="enemy-scenes" class="table"></div><p class="key">By control: the rest came from damage. Without success: how far the group got</p></div>
    <div class="part" id="enemy-helpers-part"><h3>Helpers</h3><div id="enemy-helpers" class="table"></div><p class="key">Not killed: hatched, burst or gone with the boss</p></div>
  </section>

  <section data-view="quests" hidden>
    <h2 tabindex="-1">Quests</h2>
    <div id="quests" class="table"></div>
    <p id="quests-key" class="key"><i></i> Median</p>
    <details><summary>All values</summary><div id="quests-all" class="table wide"></div></details>
  </section>

  <section data-view="quest" hidden>
    <a class="back" href="#quests">All quests</a>
    <h2 id="quest-name" tabindex="-1"></h2>
    <div id="quest" class="table"></div>
    <p class="key">Stuck: 20 min of play without progress</p>
  </section>

  <section data-view="events" hidden>
    <h2 tabindex="-1">Events</h2>
    <div id="events" class="table"></div>
    <p id="events-key" class="key"><i></i> Median</p>
    <details><summary>All values</summary><div id="events-all" class="table wide"></div></details>
  </section>

  <section data-view="event" hidden>
    <a class="back" href="#events">All events</a>
    <h2 id="event-name" tabindex="-1"></h2>
    <p id="event-stats" class="basis"></p>
    <div id="event-body">
      <div id="event-way" class="table"></div>
      <div class="part"><h3>What they did</h3><div id="event-roles" class="table"></div><p class="key">The reward is the middle one, with the range of most players</p></div>
      <div class="part"><h3>Where players leave</h3><div id="event-stages" class="table"></div></div>
      <div class="part"><h3>In the 15 minutes afterwards</h3><div id="event-after" class="table"></div></div>
      <div class="part"><h3>By version</h3><div id="event-versions" class="table"></div><p class="key">Last 60 days, all versions</p></div>
      <div class="part"><h3>Similar events</h3><div id="event-comparable" class="table"></div><p class="key">With players of about the same level and a crowd of about the same size</p></div>
      <div class="part"><h3>Last runs</h3><div id="event-runs"></div></div>
    </div>
  </section>

  ${dungeonsMarkup}

  <section data-view="economy" hidden>
    <h2 tabindex="-1">Economy</h2>
    <p id="economy-stats" class="lead"></p>
    <div id="flow" class="plot"></div>
    <div class="legend"><span><i class="in"></i>Created</span><span><i class="out"></i>Removed</span></div>
    <div class="part"><h3>Sources</h3><div id="money" class="table"></div>
      <details><summary>All values</summary><div id="money-all" class="table wide"></div></details></div>
    <div class="part"><h3>By level</h3><div id="levels" class="table"></div></div>
    <div class="part"><h3>Traded items</h3><div id="traded" class="table"></div></div>
  </section>

  <section data-view="players" hidden>
    <h2 tabindex="-1">Players</h2>
    <p id="players-stats" class="lead"></p>
    <div class="part"><h3>By first day</h3><div id="players-days" class="table compare"></div>
      <p class="key">After n days: online again on exactly that day. Days in UTC, empty until the day is over</p></div>
    <div class="part"><h3>By source</h3><div id="players-sources" class="table"></div>
      <p class="key">Source: address of the first join</p></div>
    <div class="part"><h3>By language and platform</h3><div id="players-kinds" class="table"></div></div>
    <div class="part"><h3>First session</h3><div id="players-steps" class="table"></div>
      <p class="key">Share of the accounts that joined. Only from sessions that are still kept, 30 days unless Argus is set otherwise</p></div>
  </section>

  <section data-view="change" hidden>
    <a class="back" href="#versions">All versions</a>
    <h2 id="change-name" tabindex="-1"></h2>
    <p id="change-stats" class="basis"></p>
    <div id="change-body"></div>
  </section>

  <section data-view="map" hidden>
    <h2 tabindex="-1">Map</h2>
    <div class="tabs"><div role="group" aria-label="Show"><button type="button" data-layer="presence" aria-pressed="true">Time spent</button><button type="button" data-layer="deaths" aria-pressed="false">Deaths</button></div>
      <div role="group" aria-label="Zoom"><button type="button" data-zoom="nearer" aria-label="Zoom in">+</button><button type="button" data-zoom="further" aria-label="Zoom out">−</button><button type="button" data-zoom="data">Fit data</button><button type="button" data-zoom="world">Whole world</button></div></div>
    <canvas id="map" tabindex="0" role="img" aria-label="Map"></canvas>
    <div class="scale"><span>Low</span><i></i><span id="scale"></span></div>
    <p class="key">Without dungeons and idle time</p>
    <details><summary>Busiest places</summary><div id="places" class="table"></div></details>
  </section>

  <section data-view="versions" hidden>
    <h2 tabindex="-1">Versions</h2>
    <ol id="versions"></ol>
  </section>
</div>
<footer id="state"></footer>
<div id="tip" hidden></div>`

/** Fills the element with the pages about what Argus has recorded. The hash of the address says which one. */
export function showInsights(root, {findFile, findChangedFile, openFile}) {
  root.innerHTML = markup
  const $ = id => root.querySelector('#' + id)
  const form = $('filter')
  const tip = $('tip')
  // Below these, a value is shown as uncertain and never used for a conclusion.
  const enough = 30
  const enoughCharacters = 5
  const enoughKills = 10
  const enoughRuns = 10
  let layer = 'presence'
  let round = 0
  let drawn = ''
  let shown = null
  let versions = []
  // Until somebody uses the checkbox, the page decides whether the team is shown.
  let chosen = false
  const opened = new Set()

  // Text

  const number = (value, digits = 0) => Number(value).toLocaleString('en', {maximumFractionDigits:digits})
  /** Precise enough to compare, short enough to read. */
  const rough = value => number(value, value && Math.abs(value) < 10 ? 1 : 0)
  const percent = value => value > 0 && value < .01 ? '<1%' : number(value * 100) + '%'
  const count = (value, one, many = one + 's') => `${number(value)} ${value === 1 ? one : many}`
  const readable = id => id === 'basic_attack' ? 'Basic attack' : id.replace(/^class:.*[.$]/, '').replace(/^minecraft:/, '').replace(/_/g, ' ').replace(/([a-z])([A-Z])/g, '$1 $2')
  /** The team says Vanguard, not Warrior Vanguard. */
  const discipline = id => readable(id.replace(/^(Warrior|Assassin|Paladin|Ranger|Warlock)(?=[A-Z])/, ''))
  const reasons = {COOLDOWN:'Cooldown', NO_ENERGY:'No energy', NO_TARGET:'No target', REQUIREMENT:'Condition', HURT_IMMUNITY:'Hurt immunity', INVULNERABLE:'Invulnerable'}
  const label = id => { const text = readable(id.replace(/([a-z])([A-Z])/g, '$1 $2').toLowerCase()); return text[0].toUpperCase() + text.slice(1) }
  // Attacks of a boss have names from its code, e.g. sealOwn. Spells, effects and creatures have those of their files
  const attackName = id => /^[a-z]/.test(id) ? label(id) : readable(id)
  const reason = id => reasons[id] || label(id)
  const day = time => new Date(time).toLocaleDateString('en-GB', {day:'numeric', month:'short'})
  const moment = time => new Date(time).toLocaleString('en-GB', {day:'numeric', month:'short', hour:'2-digit', minute:'2-digit'})
  /** Short values next to each other. Empty ones are left out. */
  const facts = (...values) => values.filter(Boolean).join(' · ')
  const duration = seconds => seconds === null ? '–' : seconds < 60 ? Math.round(seconds) + ' s' : seconds < 5400 ? Math.round(seconds / 60) + ' min' : seconds < 172800 ? number(seconds / 3600, 1) + ' h' : number(seconds / 86400, 1) + ' d'
  function ago(time) {
    const minutes = Math.max(0, (Date.now() - new Date(time)) / 60000), format = new Intl.RelativeTimeFormat('en')
    return minutes < 1 ? 'just now' : minutes < 60 ? format.format(-Math.round(minutes), 'minute') : minutes < 2880 ? format.format(-Math.round(minutes / 60), 'hour') : format.format(-Math.round(minutes / 1440), 'day')
  }

  // Values

  const sum = (rows, value) => rows.reduce((total, row) => total + value(row), 0)
  const best = (rows, value) => rows.reduce((first, row) => first && value(first) >= value(row) ? first : row, null)
  const highest = (rows, value) => Math.max(0, ...rows.map(value))
  function middle(values) {
    const sorted = [...values].sort((a, b) => a - b), half = sorted.length >> 1
    return sorted.length ? sorted.length % 2 ? sorted[half] : (sorted[half - 1] + sorted[half]) / 2 : 0
  }
  /** What is usual, or null if there is too little to compare with. */
  const usual = values => values.length < 3 ? null : middle(values)

  const perUse = row => row.casts ? row.damage / row.casts : 0
  const landing = row => row.casts ? Math.min(1, row.landed / row.casts) : 0
  const fewUses = row => Math.max(row.casts, row.hits) < enough
  const fewFights = row => row.fights < enough || row.characters < enoughCharacters
  const sure = {
    dealing:rows => rows.filter(row => row.casts >= enough && row.damage > 0),
    disciplines:rows => rows.filter(row => !fewFights(row))
  }

  // Building blocks

  function element(tag, text, parent, attributes = {}) {
    const made = tag === 'svg' || parent?.namespaceURI?.endsWith('svg') ? document.createElementNS('http://www.w3.org/2000/svg', tag) : document.createElement(tag)
    if (text !== null) made.textContent = text
    for (const [name, value] of Object.entries(attributes)) made.setAttribute(name, value)
    parent?.append(made)
    return made
  }
  const link = (view, name, text) => element('a', text, null, {href:`#${view}=${encodeURIComponent(name)}`})
  const skillLink = name => withEdit(link('skill', name, readable(name)), 'skills', name)
  const enemyLink = name => withEdit(link('enemy', name, readable(name)), 'enemies', name)
  const questLink = name => withEdit(link('quest', name, readable(name)), 'quests', name)
  const eventLink = name => withEdit(link('event', name, readable(name)), 'events', name)
  /** A link with a pencil to a file in the editor, or only the text if there is no such file. */
  const fileLink = (kind, name, text = readable(name)) => editLink(findFile(kind, name), text)
  /** Something with details of its own, and a pencil next to it that leads to its file. */
  function withEdit(details, kind, name) {
    const file = findFile(kind, name)
    if (!file) return details
    const both = element('span', null, null, {class:'named'}), edit = editLink(file, '')
    edit.setAttribute('aria-label', `Open ${details.textContent} in the editor`)
    both.append(details, edit)
    return both
  }
  function editLink(file, text) {
    if (!file) return text
    const made = element('a', text, null, {class:'file', title:'Open in the editor', href:`?${new URLSearchParams({type:file.type, path:file.path})}`})
    made.onclick = event => {
      if (event.ctrlKey || event.metaKey || event.shiftKey) return
      event.preventDefault()
      openFile(file.type, file.path)
    }
    const icon = element('svg', null, made, {viewBox:'0 0 24 24', 'aria-hidden':'true'})
    element('path', null, icon, {d:'M4 20h4L18.5 9.5a2.8 2.8 0 0 0-4-4L4 16v4M13.5 6.5l4 4'})
    return made
  }
  /** The heading of a single thing with a way to its file. */
  function heading(id, kind, name) {
    $(id).textContent = readable(name)
    const edit = fileLink(kind, name, 'Open in editor')
    if (edit instanceof Element) {
      edit.classList.add('edit')
      $(id).append(edit)
    }
  }

  function showTip(event, text) {
    tip.textContent = text
    tip.hidden = false
    tip.style.left = Math.max(8, Math.min(event.clientX + 14, innerWidth - tip.offsetWidth - 8)) + 'px'
    tip.style.top = Math.max(8, Math.min(event.clientY + 14, innerHeight - tip.offsetHeight - 8)) + 'px'
  }
  function explain(target, text) {
    target.onpointermove = event => showTip(event, text)
    target.onpointerleave = () => tip.hidden = true
  }

  /** A bar with a mark for the usual value. */
  function bar(parent, value, most, normal = null) {
    const track = element('span', null, parent, {class:'track', 'aria-hidden':'true'}), end = Math.max(most, normal || 0) || 1
    element('i', null, track).style.width = value / end * 100 + '%'
    if (normal !== null) element('u', null, track).style.left = normal / end * 100 + '%'
  }

  /** A table column with a bar. Rows without a value show the text alone. */
  function measure(title, rows, value, text, {normal = null, most = highest(rows, value), has = () => true, type = 'measure'} = {}) {
    return [title, row => has(row) ? value(row) : -1, (row, cell) => {
      if (!has(row)) return void element('span', text(row), cell, {class:'nothing'})
      const box = element('div', null, cell, {class:type})
      element('span', text(row), box)
      bar(box, value(row), most, normal)
    }]
  }

  /** Columns are [title, value for sorting, text or a function that fills the cell]. */
  function table(target, rows, columns, {weak = () => false, sorted = 1, limit = Infinity, things = 'rows'} = {}) {
    let ascending = false
    function draw() {
      target.replaceChildren()
      if (!rows.length) return element('p', 'No data', target, {class:'nothing'})
      const order = [...rows].sort((a, b) => {
        const one = columns[sorted][1](a), other = columns[sorted][1](b)
        return (typeof one === 'string' ? one.localeCompare(other) : one - other) * (ascending ? 1 : -1)
      })
      const made = element('table', null, target)
      const head = element('tr', null, element('thead', null, made))
      columns.forEach(([title], index) => {
        const cell = element('th', null, head, index === sorted ? {'aria-sort':ascending ? 'ascending' : 'descending'} : {})
        element('button', title + (index === sorted ? ascending ? ' ↑' : ' ↓' : ''), cell, {type:'button'}).onclick = () => {
          ascending = index === sorted ? !ascending : index === 0
          sorted = index
          draw()
          target.querySelectorAll('th button')[index].focus()
        }
      })
      const body = element('tbody', null, made)
      for (const row of order.slice(0, limit)) {
        const line = element('tr', null, body, weak(row) ? {class:'weak'} : {})
        columns.forEach(([, value, text], index) => {
          const cell = element('td', null, line), content = text ? text(row, cell) : number(value(row))
          if (content !== undefined) cell.append(content)
          if (!index && weak(row)) element('span', 'little data', cell, {class:'few'})
        })
      }
      if (rows.length > limit) element('button', `Show all ${rows.length} ${things}`, target, {type:'button', class:'more'}).onclick = () => {
        limit = Infinity
        draw()
        target.querySelector('tbody tr:last-child a')?.focus({preventScroll:true})
      }
    }
    draw()
  }

  // Overview

  /** Everything far away from the usual value, as [link, title, values as text, value, most, usual]. */
  function findings({skills, disciplines, enemies, duels, quests, events}) {
    const found = [], add = (href, title, why, ...values) => {
      const entry = {href, title, why, values}
      found.push(entry)
      return entry
    }
    const dealing = sure.dealing(skills), damage = usual(dealing.map(perUse)), hitting = usual(dealing.map(landing)), all = sum(skills, row => row.damage)
    const at = (view, name) => `#${view}=${encodeURIComponent(name)}`, against = (what, value, normal) => facts(`${what} ${value}`, `median ${normal}`)
    if (damage) {
      const strong = best(dealing, perUse)
      if (perUse(strong) >= damage * 2) add(at('skill', strong.spell), readable(strong.spell), against('Damage per use', rough(perUse(strong)), rough(damage)), perUse(strong), perUse(strong), damage)
      const missing = best(dealing, row => -landing(row))
      if (landing(missing) < .5 && landing(missing) < hitting * .75) add(at('skill', missing.spell), readable(missing.spell), against('Hit rate', percent(landing(missing)), percent(hitting)), landing(missing), 1, hitting)
    }
    const common = best(dealing, row => row.damage)
    if (common && dealing.length > 2 && common.damage / all > .25) add(at('skill', common.spell), readable(common.spell), `Share of damage ${percent(common.damage / all)}`, common.damage / all, 1, null)

    const known = sure.disciplines(disciplines), falls = usual(known.map(row => row.falls)), dealt = usual(known.map(row => row.dealt))
    if (falls !== null) {
      const strong = best(known, row => row.dealt), losing = best(known, row => row.falls)
      if (strong.dealt >= dealt * 1.3) add('#disciplines', discipline(strong.discipline), against('Damage per second', rough(strong.dealt), rough(dealt)), strong.dealt, strong.dealt, dealt).file = ['disciplines', strong.discipline]
      if (losing.falls >= .05 && losing.falls >= falls * 1.4) add('#disciplines', discipline(losing.discipline), against('Fights lost', percent(losing.falls), percent(falls)), losing.falls, losing.falls, falls).file = ['disciplines', losing.discipline]
    }
    const uneven = best(pairs(duels).filter(pair => pair.kills + pair.lost >= enoughKills), pair => pair.kills / (pair.kills + pair.lost))
    if (uneven && uneven.kills / (uneven.kills + uneven.lost) >= .7) {
      const total = uneven.kills + uneven.lost
      add('#disciplines', `${discipline(uneven.attacker)} vs ${discipline(uneven.target)}`, facts(`Wins ${percent(uneven.kills / total)}`, count(total, 'kill')), uneven.kills / total, 1, .5)
    }
    const [deadly, next] = [...enemies].sort((a, b) => b.deaths - a.deaths)
    if (deadly?.deaths >= 5 && deadly.deaths >= (next?.deaths || 0) * 1.5) {
      const all = sum(enemies, row => row.deaths)
      add(at('enemy', deadly.name), readable(deadly.name), `Player deaths ${number(deadly.deaths)} of ${number(all)}`, deadly.deaths, all, null)
    }
    const tried = quests.filter(row => !fewRuns(row)), finishing = usual(tried.map(finished)), hard = best(tried, row => -finished(row))
    if (finishing && finished(hard) <= finishing * .6) add(at('quest', hard.quest), readable(hard.quest), against('Completed', percent(finished(hard)), percent(finishing)), finished(hard), 1, finishing)
    const seen = events.filter(row => row.runs >= enoughRuns && row.present > 0), joining = usual(seen.map(joined)), ignored = best(seen, row => -joined(row))
    if (joining && joined(ignored) <= joining * .6) add('#events', readable(ignored.event), against('Joined', percent(joined(ignored)), percent(joining)), joined(ignored), 1, joining).file = ['events', ignored.event]
    return found
  }

  function overview(data) {
    const target = $('findings'), found = findings(data), {characters, hours, fights, deaths} = data.summary
    target.replaceChildren()
    const kinds = {skill:'skills', enemy:'enemies', quest:'quests', event:'events'}
    for (const {href, title, why, values, file} of found) {
      const item = element('li', null, target), row = element('a', null, item, {href}), words = element('span', null, row)
      const [kind, name] = file || [kinds[href.slice(1, href.indexOf('='))], decodeURIComponent(href.slice(href.indexOf('=') + 1))]
      const edit = kind && editLink(findFile(kind, name), '')
      if (edit) {
        edit.setAttribute('aria-label', `Open ${title} in the editor`)
        item.append(edit)
      }
      element('strong', title, words)
      element('span', why, words)
      bar(row, ...values)
    }
    if (!found.length) element('li', fights < enough ? 'Too little data' : 'No outliers', target, {class:'nothing'})
    root.querySelector('[data-view=overview] .key').hidden = !found.some(({values}) => values[2] !== null)
    $('basis').textContent = facts(count(characters, 'character'), count(Math.round(hours), 'hour'), count(fights, 'fight'), count(deaths, 'death'))
  }

  // Skills

  function step(most, ticks) {
    const size = 10 ** Math.floor(Math.log10(most || 1))
    return [.1, .2, .5, 1, 2, 5, 10].map(factor => factor * size).find(value => most / value <= ticks) || size
  }

  function scatter(rows) {
    const target = $('scatter')
    target.replaceChildren()
    const points = rows.filter(row => row.casts > 0 && row.damage > 0).map(row => ({row, x:row.casts, y:perUse(row)}))
    if (points.length < 3) return
    const width = Math.max(300, target.clientWidth), small = width < 500, height = small ? 260 : 320, left = 36, bottom = 36, up = 26, right = 12
    const xMost = highest(points, point => point.x) * 1.05, yMost = highest(points, point => point.y) * 1.1, xStep = step(xMost, 3), yStep = step(yMost, 3)
    const x = value => left + value / xMost * (width - left - right), y = value => height - bottom - value / yMost * (height - bottom - up)
    const svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, role:'group', 'aria-label':'Uses and damage per use'})
    for (let value = 0; value <= yMost; value += yStep) {
      element('line', null, svg, {class:'grid', x1:left, x2:width - right, y1:y(value), y2:y(value)})
      element('text', number(value, 1), svg, {x:left - 8, y:y(value) + 4, 'text-anchor':'end'})
    }
    for (let value = xStep; value <= xMost; value += xStep) element('text', number(value, 1), svg, {x:x(value), y:height - bottom + 16, 'text-anchor':'middle'})
    element('text', 'Damage per use', svg, {x:0, y:12})
    element('text', 'Uses', svg, {x:width - right, y:height - 4, 'text-anchor':'end'})
    const normal = sure.dealing(rows)
    if (normal.length > 2) {
      const px = x(middle(normal.map(row => row.casts))), py = y(middle(normal.map(perUse)))
      element('line', null, svg, {class:'usual', x1:left, x2:width - right, y1:py, y2:py})
      element('line', null, svg, {class:'usual', x1:px, x2:px, y1:up, y2:height - bottom})
      element('text', 'Frequent, strong', svg, {x:width - right, y:up - 8, 'text-anchor':'end'})
      if (!small) element('text', 'Rare, strong', svg, {x:left + 100, y:up - 8})
    }
    const named = []
    // Names go to the points that stand out most, the others are in the tooltip and the table.
    const far = point => Math.max(point.x / xMost, point.y / yMost)
    for (const point of [...points].sort((a, b) => far(b) - far(a))) {
      const px = x(point.x), py = y(point.y), name = readable(point.row.spell), few = fewUses(point.row)
      const spot = element('a', null, svg, {href:`#skill=${encodeURIComponent(point.row.spell)}`, tabindex:-1, 'aria-label':name})
      const mark = element('circle', null, spot, {cx:px, cy:py, r:6, opacity:few ? .4 : 1})
      const reach = element('circle', null, spot, {cx:px, cy:py, r:14, class:'reach'})
      reach.onpointermove = event => { mark.setAttribute('r', 8); showTip(event, `${name}\nDamage per use: ${rough(point.y)}\nUses: ${number(point.x)}${few ? '\nLittle data' : ''}`) }
      reach.onpointerleave = () => { mark.setAttribute('r', 6); tip.hidden = true }
      const size = name.length * 7, end = px + 12 + size > width - right, from = end ? px - 12 - size : px + 12
      const free = !named.some(other => Math.abs(other.y - py) < 16 && from < other.to && from + size > other.from) && !points.some(other => other !== point && Math.abs(y(other.y) - py) < 13 && x(other.x) > from - 8 && x(other.x) < from + size + 8)
      if (named.length < (small ? 3 : 6) && free) {
        named.push({y:py, from, to:from + size})
        element('text', name, svg, {class:'name', x:end ? px - 12 : px + 12, y:py + 4, 'text-anchor':end ? 'end' : 'start'})
      }
    }
  }

  function skills({skills:rows}) {
    const total = sum(rows, row => row.damage) || 1, dealing = sure.dealing(rows), damage = usual(dealing.map(perUse)), hitting = usual(dealing.map(landing))
    $('skills-key').hidden = damage === null
    scatter(rows)
    table($('skills'), rows, [['Skill', row => readable(row.spell), row => skillLink(row.spell)],
      measure('Share of damage', rows, row => row.damage / total, row => row.damage ? percent(row.damage / total) : 'None', {has:row => row.damage > 0}),
      measure('Damage per use', rows, perUse, row => row.casts && row.damage ? rough(perUse(row)) : row.casts && row.healing ? `Heals ${rough(row.healing / row.casts)}` : '–', {normal:damage, has:row => row.casts > 0 && row.damage > 0}),
      measure('Hit rate', rows, landing, row => row.casts && row.damage ? percent(landing(row)) : '–', {normal:hitting, most:1, has:row => row.casts > 0 && row.damage > 0})
    ], {weak:fewUses, limit:10, things:'skills'})
    table($('skills-all'), rows, [['Skill', row => readable(row.spell), row => skillLink(row.spell)], ['Damage', row => row.damage], ['Share', row => row.damage / total, row => percent(row.damage / total)],
      ['Uses', row => row.casts], ['Characters', row => row.characters], ['Damage per use', row => row.casts ? perUse(row) : -1, row => row.casts ? number(perUse(row), 1) : '–'],
      ['Hit rate', row => row.casts ? landing(row) : -1, row => row.casts ? percent(landing(row)) : '–'], ['Critical hits', row => row.hits ? row.criticals / row.hits : -1, row => row.hits ? percent(row.criticals / row.hits) : '–'],
      ['Kills', row => row.kills], ['Healing', row => row.healing], ['Failed', row => row.failed], ['Main reason', row => row.reason || '', row => row.reason ? reason(row.reason) : '–']], {weak:fewUses})
  }

  // One skill

  /** The columns that most tables of a skill share. */
  const usage = [['Uses', row => row.uses], ['Damage per use', row => row.uses ? row.damage / row.uses : -1, row => row.uses ? number(row.damage / row.uses, 1) : '–'],
    ['Damage per hit', row => row.hits ? row.damage / row.hits : -1, row => row.hits ? number(row.damage / row.hits, 1) : '–'],
    ['Hit rate', row => row.uses ? row.landed / row.uses : -1, row => row.uses ? percent(Math.min(1, row.landed / row.uses)) : '–']]
  const few = row => Math.max(row.uses, row.hits) < enough

  function part(title, parent, hint = '') {
    const box = element('div', null, parent, {class:'part'})
    element('h3', title, box)
    if (hint) element('p', hint, box, {class:'hint'})
    return box
  }

  /** Something that can be opened. The line itself already says the most important thing. */
  function fact(parent, title, answer) {
    const box = element('details', null, parent), line = element('summary', null, box)
    element('b', title, line)
    element('span', answer, line)
    box.open = opened.has(title)
    box.ontoggle = () => box.open ? opened.add(title) : opened.delete(title)
    return box
  }
  const wide = parent => element('div', null, parent, {class:'table wide'})

  function histogram(target, bars) {
    const {low, high, middle:normal} = bars[0], width = Math.max(300, target.clientWidth), height = 170, bottom = 24, up = 20, amount = 16, step = (high - low) / amount
    const tallest = highest(bars, bar => bar.amount), all = sum(bars, bar => bar.amount), each = width / amount
    const svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, role:'img', 'aria-label':`Damage per use, ${rough(low)} to ${rough(high)}, median ${rough(normal)}`})
    for (const bar of bars) {
      const tall = Math.max(5, bar.amount / tallest * (height - bottom - up)), x = (bar.bar - 1) * each, from = low + (bar.bar - 1) * step
      element('path', null, svg, {class:'bar', d:`M${x + 1} ${height - bottom}v${-(tall - 4)}q0-4 4-4h${each - 10}q4 0 4 4v${tall - 4}z`})
      explain(element('rect', null, svg, {class:'reach', x, y:0, width:each, height:height - bottom}), `Damage: ${rough(from)}–${rough(from + step)}\n${percent(bar.amount / all)} (${number(bar.amount)})`)
    }
    element('line', null, svg, {class:'grid', x1:0, x2:width, y1:height - bottom, y2:height - bottom})
    const at = (normal - low) / (high - low) * width, end = at > width / 2
    element('line', null, svg, {class:'usual', x1:at, x2:at, y1:4, y2:height - bottom})
    element('text', `Median ${rough(normal)}`, svg, {class:'name', x:at + (end ? -6 : 6), y:14, 'text-anchor':end ? 'end' : 'start'})
    element('text', `${rough(low)} damage`, svg, {x:0, y:height - 6})
    element('text', rough(high), svg, {x:width, y:height - 6, 'text-anchor':'end'})
  }

  /** Versions that only change quests, shops or the war count for the one before, so a skill keeps enough uses to compare. */
  function foldVersions(rows) {
    const folded = new Map()
    for (const row of rows) {
      const at = versions.findIndex(version => version.id === row.version), same = at < 0 ? null : versions.slice(at).find(version => version.server === versions[at].server && version.combat)
      const id = same?.id ?? row.version, known = folded.get(id)
      if (known) for (const value of ['uses', 'damage', 'hits', 'landed']) known[value] += row[value]
      else folded.set(id, {...row, version:id})
    }
    return [...folded.values()]
  }

  /** The skill was edited in this version, as far as the listed files tell. */
  const touched = (version, name) => version?.changed.some(path => path.startsWith('Spellbook/') && path.endsWith(`/${name}.yml`))

  function skillDetails(name, data) {
    const body = $('skill-body'), uses = data.uses.find(row => row.outcome === 'CAST')?.amount || 0, tried = sum(data.uses, row => row.amount)
    const damage = sum(data.targets, row => row.damage), hits = sum(data.targets, row => row.hits), stoppedHits = sum(data.targets, row => row.stopped), kills = sum(data.targets, row => row.kills)
    const healing = sum(data.heals, row => row.healing), wasted = sum(data.heals, row => row.wasted), landed = sum(data.versions, row => row.landed)
    heading('skill-name', 'skills', name)
    body.replaceChildren()
    if (!tried && !hits && !healing) return void element('p', 'No data', body, {class:'nothing'})
    const normal = data.spread[0]?.middle || (hits ? damage / hits : 0)
    element('p', facts(damage && `Median damage ${rough(normal)}`, damage && uses && `Hit rate ${percent(Math.min(1, landed / uses))}`, healing && uses && `Healing per use ${rough(healing / uses)}`,
      wasted / (healing + wasted) >= .01 && `Overhealing ${percent(wasted / (healing + wasted))}`, Math.max(uses, hits) < enough && 'Little data'), body, {class:'lead'})
    element('p', facts(uses && count(uses, 'use'), damage && `${number(damage)} damage`, damage && count(kills, 'kill'), healing && `${number(healing)} healing`), body, {class:'basis'})

    if (data.spread.length > 1) {
      const box = part('Damage per use', body)
      histogram(element('div', null, box, {class:'plot'}), data.spread)
    }
    const rows = foldVersions(data.versions).sort((a, b) => b.version - a.version), withUses = rows.filter(row => row.uses && row.damage)
    if (withUses.length) {
      const [now, before] = withUses.filter(row => !few(row)), each = row => row.damage / row.uses
      const box = part('Versions', body, before ? `Damage per use ${difference(each(before), each(now))}` : '')
      table(element('div', null, box, {class:'table'}), withUses, [['Version', row => row.version, row => {
        const version = versions.find(other => other.id === row.version), text = version ? link('change', version.id, `${row.version}, ${day(version.time)}`) : element('span', String(row.version), null), cell = element('span', null, null)
        cell.append(text)
        if (touched(version, name)) element('span', 'changed', cell, {class:'few'})
        return cell
      }], measure('Damage per use', withUses, each, row => rough(each(row))), measure('Hit rate', withUses, row => Math.min(1, row.landed / row.uses), row => percent(Math.min(1, row.landed / row.uses)), {most:1})], {weak:few, sorted:0})
    }

    const more = element('div', null, body, {class:'facts'})
    const targetName = row => row.player ? discipline(row.name) : readable(row.name)
    if (data.targets.length) {
      const box = fact(more, 'Targets', targetName(data.targets[0]))
      table(wide(box), data.targets, [['Target', targetName, (row, cell) => void cell.append(row.player ? fileLink('disciplines', row.name, targetName(row)) : enemyLink(row.name), row.player ? ' (player)' : '')], ['Hits', row => row.hits], ['Damage', row => row.damage],
        ['Damage per hit', row => row.hits ? row.damage / row.hits : 0, row => row.hits ? number(row.damage / row.hits, 1) : '–'], ['Kills', row => row.kills], ['Blocked', row => row.stopped / (row.hits + row.stopped), row => percent(row.stopped / (row.hits + row.stopped))]], {weak:row => row.hits < enough})
    }
    if (data.disciplines.length) {
      const box = fact(more, 'Disciplines', discipline(best(data.disciplines, row => row.uses || row.hits).name))
      table(wide(box), data.disciplines, [['Discipline', row => discipline(row.name), row => fileLink('disciplines', row.name, discipline(row.name))], ...usage, ['Characters', row => row.characters]], {weak:few})
    }
    if (data.levels.length) {
      const level = row => row.level === null ? 'Unknown' : `${row.level}–${row.level + 4}`
      table(wide(fact(more, 'Player level', level(best(data.levels, row => row.uses || row.hits)))), data.levels, [['Level', row => row.level ?? -1, level], ...usage], {weak:few, sorted:0})
    }
    if (rows.length) table(wide(fact(more, 'By version', count(rows.length, 'version'))), rows, [['Version', row => row.version, row => String(row.version)], ...usage], {weak:few, sorted:0})
    const failed = data.uses.filter(row => row.outcome !== 'CAST' && row.outcome !== 'RECAST'), stopped = data.results.filter(row => row.result !== 'HIT' && row.result !== 'KILL')
    if (failed.length) {
      const box = fact(more, 'Failed uses', facts(percent(sum(failed, row => row.amount) / tried), reason(failed[0].outcome)))
      table(wide(box), failed, [['Reason', row => reason(row.outcome), row => reason(row.outcome)], ['Uses', row => row.amount], ['Share', row => row.amount / tried, row => percent(row.amount / tried)]])
    }
    if (stopped.length) {
      const all = hits + stoppedHits || 1, box = fact(more, 'Blocked hits', facts(percent(sum(stopped, row => row.amount) / all), reason(stopped[0].result)))
      table(wide(box), stopped, [['Reason', row => reason(row.result), row => reason(row.result)], ['Hits', row => row.amount], ['Share', row => row.amount / all, row => percent(row.amount / all)]])
    }
    if (data.effects.length) {
      const box = fact(more, 'Effects', facts(...data.effects.slice(0, 3).map(row => `${readable(row.effect)} ${number(row.seconds, 1)} s`)))
      table(wide(box), data.effects, [['Effect', row => readable(row.effect), row => fileLink('effects', row.effect)], ['Times', row => row.amount], ['Average seconds', row => row.seconds, row => number(row.seconds, 1)], ['Main end', row => row.ended || '', row => row.ended ? reason(row.ended) : '–']])
    }
  }

  // Disciplines

  /** Each two disciplines from both sides, with the kills of the other as lost. */
  function pairs(rows) {
    const find = (one, other) => rows.find(row => row.attacker === one && row.target === other) || {kills:0, damage:0, pairs:0}
    const names = [...new Set(rows.flatMap(row => [row.attacker, row.target]))]
    return names.flatMap(attacker => names.filter(target => target !== attacker).map(target => {
      const won = find(attacker, target), lost = find(target, attacker)
      return {attacker, target, kills:won.kills, lost:lost.kills, damage:won.damage, taken:lost.damage, characters:Math.max(won.pairs, lost.pairs)}
    }))
  }

  /** Who wins, as a grid. Blue is good for the row, red is good for the column. */
  function duels(rows) {
    const target = $('duels'), all = pairs(rows).filter(pair => pair.damage || pair.taken || pair.kills || pair.lost)
    const names = [...new Set(all.map(pair => pair.attacker))].sort((a, b) => discipline(a).localeCompare(discipline(b)))
    const same = rows.filter(row => row.attacker === row.target).map(row => ({...row, lost:row.kills, taken:row.damage, characters:row.pairs}))
    target.replaceChildren()
    $('duels-more').hidden = !rows.length
    const clear = pair => pair.kills + pair.lost >= enoughKills
    if (!all.some(clear)) element('p', rows.length ? 'Too little data' : 'No data', target, {class:'nothing'})
    if (all.some(clear)) {
      const made = element('table', null, target, {class:'grid'}), head = element('tr', null, element('thead', null, made)), body = element('tbody', null, made)
      element('td', '', head)
      for (const name of names) element('th', discipline(name), head, {scope:'col'})
      for (const one of names) {
        const line = element('tr', null, body)
        element('th', discipline(one), line, {scope:'row'})
        for (const other of names) {
          const cell = element('td', null, line), pair = all.find(pair => pair.attacker === one && pair.target === other)
          if (!pair) continue
          const total = pair.kills + pair.lost, known = clear(pair)
          cell.textContent = known ? percent(pair.kills / total) : '?'
          cell.className = known ? ['bad2', 'bad1', 'even', 'good1', 'good2'][Math.min(4, Math.floor(pair.kills / total * 5))] : 'unsure'
          explain(cell, `${discipline(one)} vs ${discipline(other)}\n${count(pair.kills, 'kill')}, ${count(pair.lost, 'death')}${known ? '' : '\nLittle data'}`)
        }
      }
      const legend = element('div', null, target, {class:'legend'})
      for (const [color, text] of [['good2', 'Left wins'], ['even', 'Even'], ['bad2', 'Top wins']]) element('i', null, element('span', null, legend), {class:color}).after(text)
      element('span', `? under ${enoughKills} kills`, legend)
    }
    table($('duels-all'), [...all, ...same], [['Discipline', row => discipline(row.attacker), row => fileLink('disciplines', row.attacker, discipline(row.attacker))], ['Against', row => discipline(row.target), row => fileLink('disciplines', row.target, discipline(row.target))], ['Kills', row => row.kills], ['Deaths', row => row.lost],
      ['Damage dealt', row => row.damage], ['Damage taken', row => row.taken], ['Pairs of characters', row => row.characters]], {weak:row => row.kills + row.lost < enoughKills, sorted:2})
  }

  function dodges(rows) {
    const share = (title, part) => measure(title, rows, row => part(row) / row.dodges, row => percent(part(row) / row.dodges), {most:1}), pace = row => row.dodges / row.seconds * 60
    table($('dodges'), rows, [['Discipline', row => discipline(row.discipline), row => fileLink('disciplines', row.discipline, discipline(row.discipline))], measure('Per minute', rows, pace, row => number(pace(row), 1)),
      share('Avoided a hit', row => row.avoided), share('Left an area', row => row.escaped), share('Neither', row => row.dodges - row.avoided - row.escaped), ['By skill', row => row.skills], ['Dodges', row => row.dodges]], {weak:row => row.dodges < enough || row.characters < enoughCharacters})
  }

  function disciplines({disciplines:rows, duels:fought, dodges:rolled}) {
    const known = sure.disciplines(rows), normal = value => usual(known.map(value)), most = Math.max(highest(rows, row => row.dealt), highest(rows, row => row.healed))
    $('disciplines-key').hidden = known.length < 3
    table($('disciplines'), rows, [['Discipline', row => discipline(row.discipline), row => fileLink('disciplines', row.discipline, discipline(row.discipline))],
      measure('Damage per second', rows, row => row.dealt, row => rough(row.dealt), {normal:normal(row => row.dealt), most}),
      measure('Healing per second', rows, row => row.healed, row => row.healed >= .05 ? rough(row.healed) : 'None', {most, has:row => row.healed >= .05}),
      measure('Fights lost', rows, row => row.falls, row => percent(row.falls), {normal:normal(row => row.falls)})], {weak:fewFights})
    table($('disciplines-all'), rows, [['Discipline', row => readable(row.discipline), row => fileLink('disciplines', row.discipline)], ['Damage per second', row => row.dealt, row => number(row.dealt, 1)], ['Damage taken per second', row => row.taken, row => number(row.taken, 1)],
      ['Healing per second', row => row.healed, row => number(row.healed, 1)], ['Fights lost', row => row.falls, row => percent(row.falls)], ['Fights', row => row.fights], ['Characters', row => row.characters]], {weak:fewFights})
    duels(fought)
    dodges(rolled)
  }

  // Enemies

  const each = value => row => value(row) / row.fights
  const huntColumns = [['Fights lost', each(row => row.deaths), row => percent(row.deaths / row.fights)], ['Damage taken per fight', each(row => row.taken), row => number(row.taken / row.fights, 1)],
    ['Damage dealt per fight', each(row => row.dealt), row => number(row.dealt / row.fights, 1)], ['Kills per fight', each(row => row.kills), row => number(row.kills / row.fights, 1)], ['Fights', row => row.fights]]
  const against = ['Discipline', row => discipline(row.discipline), row => fileLink('disciplines', row.discipline, discipline(row.discipline))]
  const fewHunts = row => row.fights < enough

  function enemies({enemies:rows, hunts}) {
    // Damage decides between enemies that killed equally often.
    const most = highest(rows, row => row.damage) || 1, order = row => row.deaths + row.damage / most / 2
    const killed = measure('Players killed', rows, row => row.deaths, row => number(row.deaths), {has:row => row.deaths > 0})
    table($('enemies'), rows, [['Enemy', row => readable(row.name), row => enemyLink(row.name)], [killed[0], order, killed[2]],
      measure('Damage to players', rows, row => row.damage, row => row.damage ? number(row.damage) : 'None', {has:row => row.damage > 0}),
      ['Killed by players', row => row.kills, row => row.kills ? number(row.kills) : 'Never']], {limit:10, things:'enemies'})
    table($('enemies-all'), rows, [['Enemy', row => readable(row.name), row => enemyLink(row.name)], ['Players killed', row => row.deaths], ['Damage to players', row => row.damage], ['Killed by players', row => row.kills],
      ['Kills per 100 deaths', row => row.kills ? row.deaths / row.kills : -1, row => row.kills ? number(row.deaths / row.kills * 100, 1) : '–']])
    table($('hunts-all'), hunts, [['Enemy', row => readable(row.enemy), row => enemyLink(row.enemy)], against, ...huntColumns], {weak:fewHunts, sorted:6})
  }

  function enemyDetails({attacks, tries, phases, scenes, helpers}) {
    for (const [part, rows] of Object.entries({attacks, tries, phases, scenes, helpers})) $(`enemy-${part}-part`).hidden = !rows.length
    const few = of => row => row[of] < enoughRuns, time = (title, of) => [title, row => row[of] ?? -1, row => duration(row[of])], part = (title, one, all) => [title, row => row[all] ? row[one] / row[all] : -1, row => partOf(row[one], row[all])]
    const tried = row => row.hits + row.dodged
    if (attacks.length) table($('enemy-attacks'), attacks, [['Attack', row => attackName(row.attack), row => fileLink('skills', row.attack, attackName(row.attack))], measure('Per hit', attacks, row => row.share ?? 0, row => row.share === null ? '–' : percent(row.share), {has:row => row.share !== null}),
      ['Hits', row => row.hits], ['Dodged', row => row.dodged / tried(row), row => partOf(row.dodged, tried(row))], ['Last hit', row => row.kills], ['Damage', row => row.damage]], {weak:row => tried(row) < enoughRuns, sorted:5, limit:25, things:'attacks'})
    if (tries.length) table($('enemy-tries'), tries, [['Players', row => -row.players, row => String(row.players)], part('Won', 'won', 'tries'), time('Time to win', 'seconds'), time('Time to lose', 'lasted'), ['Health left', row => row.health ?? -1, row => row.health === null ? '–' : percent(row.health)]], {weak:few('tries'), sorted:0})
    if (phases.length) table($('enemy-phases'), phases, [['Phase', row => -row.phase, row => String(row.phase + 1)], ['Reached', row => row.reached], part('Passed', 'passed', 'reached'), time('Usual time', 'seconds'), ['Kneels', row => row.kneels / row.reached, row => number(row.kneels / row.reached, 1)]], {weak:few('reached'), sorted:0})
    if (scenes.length) table($('enemy-scenes'), scenes, [['Scene', row => attackName(row.name), row => attackName(row.name)], part('Stopped', 'stopped', 'times'), time('After', 'seconds'), ['By control', row => row.control ?? -1, row => row.control === null ? '–' : percent(row.control)],
      ['Without success', row => row.progress ?? -1, row => row.progress === null ? '–' : percent(row.progress)]], {weak:few('times')})
    if (helpers.length) table($('enemy-helpers'), helpers, [['Helper', row => readable(row.name), row => enemyLink(row.name)], part('Killed', 'killed', 'amount'), time('Killed after', 'seconds'), time('Otherwise gone after', 'lasted')], {weak:few('amount')})
  }

  function enemy({enemies:rows, hunts, enemy:details}, name) {
    const known = rows.find(row => row.name === name), met = hunts.filter(row => row.enemy === name), sureOnes = met.filter(row => !fewHunts(row)), taken = each(row => row.taken), lost = each(row => row.deaths)
    heading('enemy-name', 'enemies', name)
    $('enemy').hidden = $('enemy-more').hidden = !met.length
    enemyDetails(details)
    $('enemy-stats').textContent = known ? facts(`Player deaths ${number(known.deaths)}`, `Killed ${number(known.kills)}`) : 'No data'
    if (!met.length) return
    table($('enemy'), met, [against, measure('Damage taken per fight', met, taken, row => rough(taken(row)), {normal:usual(sureOnes.map(taken))}), measure('Fights lost', met, lost, row => lost(row) ? percent(lost(row)) : 'None', {has:row => row.deaths > 0})], {weak:fewHunts})
    table($('enemy-all'), met, [against, ...huntColumns], {weak:fewHunts, sorted:5})
  }

  // Quests and events

  const finished = row => row.completed / row.runs
  const joined = row => row.present ? Math.min(1, row.participants / row.present) : 0
  const fewRuns = row => row.runs < enoughRuns || row.characters < enoughCharacters
  const stageOf = row => row.stage === null ? '–' : `${row.stage + 1} of ${row.stages}`

  function quests({quests:rows}) {
    const normal = usual(rows.filter(row => !fewRuns(row)).map(finished)), name = ['Quest', row => readable(row.quest), row => questLink(row.quest)], stage = ['Main stop', row => row.stage ?? -1, stageOf]
    $('quests-key').hidden = normal === null
    table($('quests'), rows, [name, ['Started', row => row.runs], measure('Completed', rows, finished, row => percent(finished(row)), {normal, most:1}), stage], {weak:fewRuns, limit:15, things:'quests'})
    table($('quests-all'), rows, [name, ['Started', row => row.runs], ['Completed', row => row.completed], ['Dropped', row => row.dropped], ['Open', row => row.runs - row.completed - row.dropped], ['Characters', row => row.characters],
      ['Median time', row => row.seconds ?? -1, row => duration(row.seconds)], stage], {weak:fewRuns})
  }

  function quest({quest:{stages}}, name) {
    heading('quest-name', 'quests', name)
    const most = highest(stages, row => row.reached), weak = row => row.reached < enoughRuns, stage = ['Stage', row => -row.stage, row => String(row.stage + 1)]
    table($('quest'), stages, [stage, measure('Reached', stages, row => row.reached, row => number(row.reached), {most}), measure('Passed', stages, row => row.passed / row.reached, row => percent(row.passed / row.reached), {most:1}),
      ['Stuck', row => row.stuck], ['Dropped', row => row.dropped], ['Deaths', row => row.deaths], ['Median play time', row => row.seconds ?? -1, row => duration(row.seconds)]], {weak, sorted:0})
  }

  function events({events:rows}) {
    const known = rows.filter(row => row.runs >= enoughRuns), normal = value => usual(known.map(value)), weak = row => row.runs < enoughRuns, name = ['Event', row => readable(row.event), row => eventLink(row.event)]
    $('events-key').hidden = known.length < 3
    table($('events'), rows, [name, ['Runs', row => row.runs], measure('Completed', rows, finished, row => percent(finished(row)), {normal:normal(finished), most:1}),
      measure('Joined', rows, joined, row => row.present ? percent(joined(row)) : '–', {normal:normal(joined), most:1, has:row => row.present > 0})], {weak, limit:15, things:'events'})
    table($('events-all'), rows, [name, ['Runs', row => row.runs], ['Completed', row => row.completed], ['Failed', row => row.failed], ['Other end', row => row.runs - row.completed - row.failed], ['Without players', row => row.ignored],
      ['Players nearby', row => row.present, row => number(row.present, 1)], ['Players joined', row => row.participants, row => number(row.participants, 1)], ['Median time', row => row.seconds ?? -1, row => duration(row.seconds)], ['Main stop', row => row.stage ?? -1, stageOf]], {weak})
  }

  /** A part next to what it is a part of, because 50% of two players says nothing. */
  const partOf = (part, all) => all ? `${percent(part / all)} (${number(part)} of ${number(all)})` : '–'
  const roles = {FIGHTER:'Fighting', SUPPORT:'Healing and helping', TASKS:'Tasks', NONE:'Did not take part'}
  const outcomes = {COMPLETED:'Completed', FAILED:'Failed'}
  const activities = {IDLE:'Stood around'}
  function nextThing(next) {
    const [, kind, name] = next.match(/^(?:([A-Z]+):)?(.*)$/)
    return kind === 'EVENT' ? eventLink(name) : kind === 'QUEST' ? questLink(name) : kind === 'ACTIVITY' ? activities[name] || label(name) : 'Left the server'
  }

  function event({event:{summary:[all], roles:did, stages, after, versions:changes, comparable, runs}}, name) {
    heading('event-name', 'events', name)
    $('event-body').hidden = !all.runs
    $('event-stats').textContent = all.runs ? facts(count(all.runs, 'run'), count(all.characters, 'character'), `${number(all.completed)} completed`, `${number(all.failed)} failed`, all.interrupted && `${number(all.interrupted)} ended otherwise`,
      all.seconds !== null && `usually ${duration(all.seconds)}`, all.team && !form.marked.checked && `${count(all.team, 'team member')} hidden`) : 'No data'
    if (!all.runs) return
    // Runs from before visits were recorded would look like nobody had come.
    const way = [['Runs with players', all.runs - all.ignored, all.runs, 'runs'], ['Took part after arriving', all.helped, all.arrivals, 'arrivals'], ['Got a reward', all.paid, all.helped, 'who took part'], ['Took part again later', all.returned, all.helpers, 'characters']]
    const few = ([, , of, what]) => of < (what === 'characters' ? enoughCharacters : enoughRuns)
    table($('event-way'), way, [['', row => -way.indexOf(row), row => row[0]], measure('Share', way, row => row[2] ? row[1] / row[2] : 0, row => row[2] ? percent(row[1] / row[2]) : '–', {most:1, has:row => row[2] > 0}), ['Basis', row => row[2], row => `${number(row[1])} of ${number(row[2])} ${row[3]}`]], {weak:few, sorted:0})
    const visits = sum(did, row => row.visits), thin = row => row.visits < enoughRuns
    table($('event-roles'), did, [['Part', row => roles[row.role], row => roles[row.role]], measure('Players', did, row => row.visits, row => partOf(row.visits, visits), {most:visits}), ['Stayed to the end', row => row.stayed / row.visits, row => partOf(row.stayed, row.visits)],
      ['Rewarded', row => row.paid / row.visits, row => partOf(row.paid, row.visits)], ['Usual XP', row => row.experience ?? -1, row => row.experience === null ? '–' : number(row.experience)],
      ['Usual Herone', row => row.herone ?? -1, row => row.herone === null ? '–' : row.low === row.high ? number(row.herone) : `${number(row.herone)} (${number(row.low)}–${number(row.high)})`]], {weak:thin})
    table($('event-stages'), stages.filter(row => row.stage !== null), [['Stage', row => -row.stage, row => String(row.stage + 1)], ['Players there', row => row.there], ['Arrived in it', row => row.arrived], measure('Left in it', stages, row => row.there ? row.gone / row.there : 0, row => partOf(row.gone, row.there), {most:1, has:row => row.there > 0}),
      ['Of them had helped', row => row.helpers], ['Runs that ended here', row => row.ended]], {weak:row => row.there < enoughRuns, sorted:0})
    const left = sum(after, row => row.amount)
    table($('event-after'), after, [['Next', row => readable(row.next), row => nextThing(row.next)], measure('Players', after, row => row.amount, row => partOf(row.amount, left), {most:left})])
    const share = (title, part, of) => [title, row => row[of] ? row[part] / row[of] : -1, row => partOf(row[part], row[of])]
    table($('event-versions'), changes, [['Version', row => new Date(row.time ?? 0).getTime(), row => row.version === null ? 'Before the first known change' : Object.assign(link('change', String(row.version), `${row.version}, ${day(row.time)}`), {title:row.author || ''})], ['Runs', row => row.runs],
      share('Completed', 'completed', 'runs'), share('Took part', 'helped', 'arrivals'), share('Left early', 'gone', 'arrivals'), ['Usual time', row => row.seconds ?? -1, row => duration(row.seconds)]], {weak:row => row.runs < enoughRuns, sorted:0})
    const similar = [...(all.arrivals ? [{event:name, own:true, runs:all.runs, completed:all.completed / all.runs, arrivals:all.arrivals, helped:all.helped, gone:sum(did, row => row.visits - row.stayed)}] : []), ...comparable]
    if (comparable.length) table($('event-comparable'), similar, [['Event', row => readable(row.event), row => row.own ? 'This event' : eventLink(row.event)], ['Runs', row => row.runs], ['Completed', row => row.completed, row => percent(row.completed)], share('Took part', 'helped', 'arrivals'), share('Left early', 'gone', 'arrivals')], {weak:row => row.runs < enoughRuns, sorted:0})
    else $('event-comparable').replaceChildren(element('p', 'None with at least 5 runs', null, {class:'nothing'}))
    const list = $('event-runs')
    list.replaceChildren()
    if (!runs.length) element('p', 'No data', list, {class:'nothing'})
    for (const run of runs) {
      const entry = element('details', null, list), clock = seconds => `${Math.floor(Math.max(0, seconds) / 60)}:${String(Math.floor(Math.max(0, seconds) % 60)).padStart(2, '0')}`
      element('summary', facts(moment(run.time), outcomes[run.outcome] || label(run.outcome), duration(run.seconds), count(run.visits.length, 'player'), run.outcome !== 'COMPLETED' && run.stages > 1 && `ended in stage ${run.stage + 1} of ${run.stages}`, run.site && readable(run.site), run.version && `version ${run.version}`), entry)
      const target = element('div', null, entry, {class:'table'})
      // Only the ones that somebody opens are drawn.
      entry.ontoggle = () => {
        if (!entry.open || target.childElementCount) return
        if (!run.visits.length) return void element('p', run.participants ? 'Players of this run were not recorded yet' : 'Nobody came', target, {class:'nothing'})
        table(target, run.visits, [['Player', row => -row.at, row => `Level ${row.level ?? '?'}${row.team ? ' (team)' : ''}`], ['Arrived', row => row.at, row => `${clock(row.at)}, stage ${row.joined + 1}`], ['There for', row => row.seconds, row => duration(row.seconds)],
          ['Until', row => row.left, row => row.stayed ? 'The end' : `Stage ${row.left + 1}`], ['Points', row => row.points], ['Tasks', row => row.tasks], ['Kills', row => row.kills], ['Uses', row => row.interactions], ['Helping', row => row.support],
          ['XP', row => row.experience, row => row.paid ? number(row.experience) : '–'], ['Herone', row => row.herone, row => row.paid ? number(row.herone) : '–']], {sorted:0})
      }
    }
  }

  // Economy

  const signed = value => (value > 0 ? '+' : '') + number(value)

  function flow(days) {
    const target = $('flow')
    target.replaceChildren()
    if (days.length < 2) return
    const width = Math.max(300, target.clientWidth), height = 200, bottom = 22, up = 8, left = 56, most = Math.max(highest(days, row => row.created), highest(days, row => row.removed)) || 1
    const each = (width - left) / days.length, zero = up + (height - bottom - up) / 2, tall = value => value / most * (zero - up), wide = Math.min(48, each - 4)
    const svg = element('svg', null, target, {viewBox:`0 0 ${width} ${height}`, role:'img', 'aria-label':'Money created and removed per day'})
    for (const value of [most, 0, -most]) {
      element('line', null, svg, {class:'grid', x1:left, x2:width, y1:zero - tall(value), y2:zero - tall(value)})
      element('text', rough(value), svg, {x:left - 8, y:zero - tall(value) + 4, 'text-anchor':'end'})
    }
    days.forEach((row, index) => {
      const x = left + index * each + (each - wide) / 2
      element('rect', null, svg, {class:'bar', x, y:zero - tall(row.created), width:wide, height:tall(row.created)})
      element('rect', null, svg, {class:'bar out', x, y:zero, width:wide, height:tall(row.removed)})
      if (days.length < 8 || index % 2 === 0) element('text', day(row.day), svg, {x:x + wide / 2, y:height - 6, 'text-anchor':'middle'})
      explain(element('rect', null, svg, {class:'reach', x:left + index * each, y:0, width:each, height}), `${day(row.day)}\nCreated: ${number(row.created)}\nRemoved: ${number(row.removed)}\nNet: ${signed(row.created - row.removed)}`)
    })
  }

  function economy({money:rows, moneydays:days, moneylevels:levels, traded}) {
    const created = sum(rows, row => row.created), removed = sum(rows, row => row.removed), most = Math.max(highest(rows, row => row.created), highest(rows, row => row.removed)), flows = rows.filter(row => row.created || row.removed)
    $('economy-stats').textContent = facts(`Created ${number(created)}`, `Removed ${number(removed)}`, `Net ${signed(created - removed)}`)
    flow(days)
    root.querySelector('[data-view=economy] .legend').hidden = days.length < 2
    const source = ['Source', row => label(row.source), row => label(row.source)]
    table($('money'), flows, [source, measure('Created', flows, row => row.created, row => number(row.created), {most, has:row => row.created > 0}), measure('Removed', flows, row => row.removed, row => number(row.removed), {most, has:row => row.removed > 0, type:'measure out'}),
      ['Net', row => row.created - row.removed, row => signed(row.created - row.removed)]])
    table($('money-all'), rows, [source, ['Created', row => row.created], ['Removed', row => row.removed], ['Transferred', row => row.moved], ['Payments', row => row.payments], ['Characters', row => row.characters]])
    const hourly = row => row.created / row.hours, spent = row => row.removed / row.hours, peak = Math.max(highest(levels, hourly), highest(levels, spent))
    table($('levels'), levels, [['Level', row => -row.level, row => `${row.level}–${row.level + 4}`], measure('Earned per hour', levels, hourly, row => rough(hourly(row)), {most:peak}), measure('Spent per hour', levels, spent, row => rough(spent(row)), {most:peak, type:'measure out'}),
      ['Hours', row => row.hours, row => number(row.hours, 1)]], {weak:row => row.characters < enoughCharacters, sorted:0})
    table($('traded'), traded, [['Item', row => readable(row.item.replace(/^erethon:/, '')), row => fileLink('items', row.item, readable(row.item.replace(/^erethon:/, '')))], ['Type', row => label(row.source), row => label(row.source)], ['Trades', row => row.trades], ['Characters', row => row.characters], ['Money', row => row.money]], {sorted:4, limit:10, things:'items'})
  }

  // Players

  const fewAccounts = row => row.accounts < enoughCharacters
  const languages = new Intl.DisplayNames('en', {type:'language'})
  function language(code) {
    try {
      return languages.of(code) || code
    } catch {
      return code
    }
  }

  function players({players:cohorts, playersources:sources, playerkinds:clients, playersteps:[steps]}) {
    const all = sum(cohorts, row => row.accounts), joined = steps?.joined || 0
    // Only the first days that are old enough say who came back.
    const returned = after => { const known = cohorts.filter(row => row[after] !== null); return partOf(sum(known, row => row[after]), sum(known, row => row.accounts)) }
    $('players-stats').textContent = all || joined ? facts(`New accounts ${number(all)}`, `Back after 1 day ${returned('back1')}`, `After 7 days ${returned('back7')}`, `After 14 days ${returned('back14')}`,
      `Pack loaded ${partOf(steps?.loaded, joined)}`, `Median pack time ${duration(steps?.pack_seconds ?? null)}`, all < enoughCharacters && 'Little data') : 'No data'
    const back = days => [`After ${count(days, 'day')}`, row => row['back' + days] === null ? -1 : row['back' + days] / row.accounts, row => row['back' + days] === null ? '' : percent(row['back' + days] / row.accounts)]
    table($('players-days'), cohorts, [['First day', row => new Date(row.first_day).getTime(), row => day(row.first_day)], ['New accounts', row => row.accounts], ...[1, 3, 7, 14, 30].map(back),
      ['Minutes on first day', row => row.minutes, row => rough(row.minutes)]], {weak:fewAccounts, sorted:0, limit:14, things:'days'})
    const ratio = (title, some, of) => [title, row => row[of] ? row[some] / row[of] : -1, row => partOf(row[some], row[of])]
    const groups = (target, rows, name, things) => table(target, rows, [name, measure('New accounts', rows, row => row.accounts, row => number(row.accounts)), ratio('After 1 day', 'back1', 'of1'), ratio('After 7 days', 'back7', 'of7'),
      ratio('Pack loaded', 'loaded', 'joined')], {weak:fewAccounts, limit:10, things})
    const source = row => row.source || 'unknown', client = row => facts(row.language ? language(row.language) : 'unknown', row.platform && label(row.platform))
    groups($('players-sources'), sources, ['Source', source, source], 'sources')
    groups($('players-kinds'), clients, ['Language and platform', client, client], 'groups')
    const way = joined ? [['Joined', joined], ['Asked for the pack', steps.asked], ['Pack loaded', steps.loaded], ['10 minutes on the first day', steps.stayed], ['Level 2 on the first day', steps.level2],
      ['Level 5 at any time', steps.level5], ['Back on a later day', steps.back]] : []
    table($('players-steps'), way, [['Step', row => -way.indexOf(row), row => row[0]], measure('Accounts', way, row => row[1], row => number(row[1]), {most:joined}), ['Share', row => row[1] / joined, row => percent(row[1] / joined)]],
      {weak:() => joined < enoughCharacters, sorted:0})
  }

  // Before and after

  const relative =(before, now) => before ? now / before - 1 : now ? Infinity : 0
  /** The change in words, like "12 → 15 (+25%)". A share has no percentage of its own. */
  function difference(before, now, text = rough) {
    const by = text === percent ? 0 : relative(before, now)
    return `${text(before)} → ${text(now)}${Number.isFinite(by) && Math.abs(by) >= .005 ? ` (${by > 0 ? '+' : '−'}${percent(Math.abs(by))})` : ''}`
  }
  const share = (value, all) => all ? Math.min(1, value / all) : 0

  /** What is compared for each kind: [column, value, text], and the amount of data behind it. */
  const compared = {
    skills:{title:'Skills', name:skillLink, size:['Uses', row => Math.max(row.uses, row.hits)], least:enough, values:[['Damage per use', row => row.uses ? row.damage / row.uses : row.hits ? row.damage / row.hits : 0, rough], ['Healing per use', row => row.uses ? row.healing / row.uses : 0, rough], ['Hit rate', row => share(row.landed, row.uses), percent]]},
    disciplines:{title:'Disciplines', name:id => fileLink('disciplines', id, discipline(id)), size:['Fights', row => row.fights], least:enough, values:[['Damage per second', row => row.dealt, rough], ['Fights lost', row => row.falls, percent]]},
    enemies:{title:'Enemies', name:enemyLink, size:['Fights', row => row.fights], least:enough, values:[['Damage taken per fight', row => row.fights ? row.taken / row.fights : 0, rough], ['Fights lost', row => share(row.deaths, row.fights), percent]]},
    quests:{title:'Quests', name:questLink, size:['Started', row => row.runs], least:enoughRuns, values:[['Completed', row => share(row.completed, row.runs), percent]]},
    events:{title:'Events', name:id => fileLink('events', id), size:['Runs', row => row.runs], least:enoughRuns, values:[['Completed', row => share(row.completed, row.runs), percent], ['Joined', row => share(row.participants, row.present), percent]]},
    money:{title:'Economy per day', name:label, values:[['Created', row => row.created, rough], ['Removed', row => row.removed, rough]]}
  }

  function change({change:data}) {
    const body = $('change-body')
    body.replaceChildren()
    $('change-name').textContent = data ? `Version ${data.id}` : 'Unknown version'
    $('change-stats').textContent = data ? facts(moment(data.time), data.author || 'Server start', `±${count(Number(form.days.value), 'day')}`, data.others && count(data.others, 'other version')) : ''
    if (!data) return
    let any = false
    for (const [kind, {title, name, size, least, values}] of Object.entries(compared)) {
      const changed = new Set(data.changed.filter(item => item.kind === kind).map(item => item.name))
      const isChanged = row => changed.has(row.name) || kind === 'events' && [...changed].some(file => row.name.startsWith(file + '_'))
      const names = [...new Set([...data[kind].map(row => row.name), ...changed])], half = (name, after) => data[kind].find(row => row.name === name && row.after === after)
      const rows = names.map(name => ({name, before:half(name, false), after:half(name, true)})).filter(row => row.before && row.after || isChanged(row) && (row.before || row.after || !data[kind].some(other => other.name.startsWith(row.name + '_'))))
      if (kind === 'money') for (const row of rows) for (const [part, days] of [['before', data.before], ['after', data.after]]) if (row[part]) row[part] = {...row[part], created:row[part].created / days, removed:row[part].removed / days}
      const weak = row => !row.before || !row.after || size && Math.min(size[1](row.before), size[1](row.after)) < least
      const strongest = row => weak(row) ? 0 : Math.max(...values.map(([, value]) => Math.min(9, Math.abs(relative(value(row.before), value(row.after))))))
      if (!rows.length) continue
      any = true
      const shows = values.filter(([, value]) => rows.some(row => row.before && value(row.before) || row.after && value(row.after)))
      const columns = [['Name', row => isChanged(row) * 100 + strongest(row), (row, cell) => {
        cell.append(name(row.name))
        if (isChanged(row)) element('span', 'changed', cell, {class:'few'})
      }], ...shows.map(([column, value, text]) => [column, row => row.before && row.after ? Math.min(9, relative(value(row.before), value(row.after))) : -9,
        row => row.before && row.after ? value(row.before) || value(row.after) ? difference(value(row.before), value(row.after), text) : '–' : `${row.before ? text(value(row.before)) : '–'} → ${row.after ? text(value(row.after)) : '–'}`])]
      if (size) columns.push([size[0], row => row.after ? size[1](row.after) : 0, row => `${row.before ? number(size[1](row.before)) : 0} → ${row.after ? number(size[1](row.after)) : 0}`])
      table(element('div', null, part(title, body), {class:'table compare'}), rows, columns, {weak, sorted:0, limit:Math.max(8, rows.filter(isChanged).length), things:title.toLowerCase()})
    }
    if (!any) element('p', 'No data', body, {class:'nothing'})
  }

  // Map

  const amount = value => layer === 'deaths' ? count(value, 'death') : value < 3600 ? count(Math.max(1, Math.round(value / 60)), 'minute') : count(Math.round(value / 3600), 'hour')
  let map = null

  function places(cells) {
    // The terrain is large, so it is only fetched when somebody opens the map.
    if (!map) {
      map = new HeatMap($('map'), (event, x, z, size, value) => {
        if (event) showTip(event, `${value ? amount(value) : layer === 'deaths' ? 'No deaths' : 'No visits'}\n${x}, ${z}${size > 16 ? ` (${size} blocks)` : ''}`)
        else tip.hidden = true
      })
      map.onScale = (most, size) => $('scale').textContent = most ? `${amount(most)} per ${size} blocks` : 'High'
    }
    const busiest = best(cells, cell => cell.value), deaths = layer === 'deaths'
    table($('places'), [...cells].sort((a, b) => b.value - a.value).slice(0, 50), [['Place (x, z)', cell => cell.x, cell => `${cell.x}, ${cell.z}`],
      measure(deaths ? 'Deaths' : 'Time spent', cells, cell => cell.value, cell => deaths ? number(cell.value) : amount(cell.value), {most:busiest?.value || 0})])
    map.set(cells)
  }

  // Versions

  const kinds = [['plugin:', 'Plugins'], ['Spellbook/spells/', 'Skills'], ['Spellbook/', 'Spellbook'], ['Aether/creatures/', 'Enemies'], ['Hephaestus/shops/', 'Shops'], ['Hephaestus/', 'Items'], ['Hecate/classes/', 'Classes'], ['Hecate/traitlines/', 'Traits'],
    ['Ariadne/', 'Dungeons'], ['QuestsXL/quests/', 'Quests'], ['QuestsXL/', 'Events'], ['Factions/buildings/', 'Buildings'], ['Factions/', 'War'], ['', 'Other settings']]

  function timeline() {
    const target = $('versions')
    target.replaceChildren()
    if (!versions.length) element('li', 'No data', target, {class:'nothing'})
    versions.forEach((version, index) => {
      const line = element('li', null, target), title = element('div', null, line), changes = element('div', null, line, {class:'changes'})
      element('strong', `Version ${version.id}`, title)
      if (!index) element('span', 'newest', title, {class:'few'})
      element('small', `${moment(version.time)}, ${version.author ? 'by ' + version.author : 'server start'}`, title)
      if (!version.changed.length) element('p', 'First version', changes)
      const groups = Map.groupBy(version.changed, path => kinds.find(([start]) => path.startsWith(start)))
      for (const [[start, kind], paths] of groups) {
        const shows = path => {
          const name = path.slice(start.startsWith('plugin') ? start.length : path.lastIndexOf('/') + 1).replace(/\.yml$/, '')
          return kind === 'Skills' ? skillLink(name) : kind === 'Enemies' ? enemyLink(name) : kind === 'Quests' ? questLink(name) : editLink(findChangedFile(path), readable(name))
        }
        const join = (parent, some) => some.forEach((path, place) => parent.append(place ? ', ' : '', shows(path)))
        const row = element('p', null, changes)
        element('span', kind + ': ', row)
        join(row, paths.slice(0, 5))
        if (paths.length > 5) {
          const more = element('details', null, changes)
          element('summary', `${paths.length - 5} more`, more)
          join(element('p', null, more), paths.slice(5))
        }
      }
      if (version.amount > version.changed.length) element('p', `+${number(version.amount - version.changed.length)}`, changes)
      if (version.changed.length) element('a', 'Before / after', line, {href:`#change=${version.id}`, 'aria-label':`Before and after version ${version.id}`})
    })
  }

  // Loading

  const dungeons = dungeonPages(root, {element, table, measure, part, explain, showTip, hideTip:() => tip.hidden = true, facts, number, rough, percent, count, readable, attackName, discipline, duration, moment, day, fileLink, skillLink, enemyLink, sum, highest})
  const views = {
    overview:{needs:() => ['skills', 'disciplines', 'enemies', 'duels', 'quests', 'events'], draw:overview},
    skills:{needs:() => ['skills'], draw:skills},
    skill:{needs:() => ['skill'], draw:(data, name) => skillDetails(name, data.skill), title:readable, under:'skills'},
    disciplines:{needs:() => ['disciplines', 'duels', 'dodges'], draw:disciplines},
    enemies:{needs:() => ['enemies', 'hunts'], draw:enemies},
    enemy:{needs:() => ['enemies', 'hunts', 'enemy'], draw:enemy, title:readable, under:'enemies'},
    quests:{needs:() => ['quests'], draw:quests},
    quest:{needs:() => ['quest'], draw:quest, title:readable, under:'quests'},
    events:{needs:() => ['events'], draw:events},
    event:{needs:() => ['event'], draw:event, title:readable, under:'events'},
    dungeons:{needs:() => ['dungeonruns'], draw:dungeons.overview, own:true, whole:true},
    dungeonrun:{needs:() => ['dungeonruns', 'dungeonrun'], draw:dungeons.single, title:readable, under:'dungeons', own:true, whole:true},
    economy:{needs:() => ['money', 'moneydays', 'moneylevels', 'traded'], draw:economy},
    players:{needs:() => ['players', 'playersources', 'playerkinds', 'playersteps'], draw:players, own:true, accounts:true},
    change:{needs:() => ['change'], draw:change, title:id => `Version ${id}`, under:'versions', own:true},
    map:{needs:() => [layer], draw:data => places(data[layer])},
    versions:{needs:() => [], draw:timeline, own:true}
  }

  /** The view and, for a single thing, its name. */
  function route() {
    const [, view, name] = location.hash.match(/^#(\w+)(?:=(.+))?$/) || []
    if (!Object.hasOwn(views, view || '') || Boolean(views[view].title) !== Boolean(name)) return {view:'overview', name:''}
    try {
      return {view, name:name ? decodeURIComponent(name) : ''}
    } catch {
      return {view:'overview', name:''}
    }
  }

  async function get(name, more = {}) {
    let answer
    try {
      answer = await fetch(`/api/insights/${name}?${new URLSearchParams(Object.entries({...Object.fromEntries(new FormData(form)), ...more}))}`, {headers:{Accept:'application/json'}})
    } catch {
      throw new Error('No connection')
    }
    if (answer.status === 401) throw new Error('Session expired')
    if (!answer.ok) throw new Error((await answer.json().catch(() => ({}))).error || 'Database unavailable')
    return answer.json()
  }

  function show(what) {
    $('loading').hidden = what !== 'loading'
    $('problem').hidden = what !== 'problem'
    $('empty').hidden = what !== 'empty'
    root.querySelectorAll('[data-view]').forEach(section => section.hidden = section.dataset.view !== what)
  }

  const widest = () => form.days.value === '14' && !form.context.value && !form.version.value

  async function load() {
    const current = ++round, {view, name} = route(), {needs, draw, title, under, own, whole, accounts = false} = views[view], key = view + '=' + name
    tip.hidden = true
    root.querySelectorAll('nav a').forEach(entry => entry.hash === '#' + (under || view) ? entry.setAttribute('aria-current', 'page') : entry.removeAttribute('aria-current'))
    // On a phone the views do not fit next to each other.
    const nav = root.querySelector('nav'), here = nav.querySelector('[aria-current]')
    nav.scrollLeft = here.offsetLeft - nav.offsetLeft - (nav.clientWidth - here.offsetWidth) / 2
    // These have filters of their own or none.
    form.hidden = whole || view === 'versions'
    form.version.parentElement.hidden = view === 'change' || accounts
    // Accounts are not recorded by place or version.
    form.context.parentElement.hidden = accounts
    // Who comes back after 30 days needs first days that are older than everything else is kept.
    for (const option of form.days.options) if (Number(option.value) > 14) option.hidden = option.disabled = !accounts
    if (!accounts && Number(form.days.value) > 14) form.days.value = '14'
    // The old values stay visible while the filter changes, but never those of another view.
    root.querySelector('.views').setAttribute('aria-busy', 'true')
    if (drawn !== key) show('loading')
    $('note').hidden = true
    try {
      const names = ['summary', 'state', 'versions', ...needs()]
      const answers = await Promise.all(names.map(each => get(each, each === 'change' ? {version:name} : each === view && title ? {name} : accounts ? {context:'', version:''} : {})))
      // Something else was chosen in the meantime.
      if (current !== round) return
      const data = Object.fromEntries(names.map((each, index) => [each, answers[index]]))
      data.summary = data.summary[0]
      data.state = data.state[0]
      const {characters, fights, marked_characters:marked} = data.summary, {latest, lost} = data.state
      if (!chosen && !form.marked.checked && !characters && marked) {
        form.marked.checked = true
        return load()
      }
      versions = data.versions
      if (form.version.length === 1) for (const version of versions) element('option', `${version.id}, from ${day(version.time)}`, form.version, {value:version.id})
      const automatic = form.marked.checked && !chosen
      $('hidden').textContent = marked && !form.marked.checked ? `(${number(marked)} hidden)` : ''
      $('note').hidden = own || !automatic
      $('note').textContent = 'Team and bots only'
      $('state').replaceChildren(latest ? `Updated ${ago(latest)}` : 'No data')
      $('state').title = latest ? moment(latest) : ''
      if (lost) $('state').append(', ', element('b', `${count(lost, 'record')} lost (14 days)`, null))
      if (!own && !characters && !fights) {
        drawn = ''
        $('empty').querySelector('h2').textContent = 'No data'
        $('empty').querySelector('p').textContent = marked ? 'Team and bots hidden' : ''
        $('empty').querySelector('button').hidden = widest() || !latest
        return show('empty')
      }
      // Charts and the map need to know their size, so the view is visible before it is drawn.
      show(view)
      draw(data, name)
      if (shown !== null && shown !== key) {
        root.querySelector(`[data-view=${view}] h2`).focus({preventScroll:true})
        scrollTo(0, 0)
      }
      drawn = shown = key
    } catch (problem) {
      if (current !== round) return
      drawn = ''
      $('problem').querySelector('h2').textContent = 'Loading failed'
      $('problem').querySelector('p').textContent = problem.message
      show('problem')
    } finally {
      if (current === round) root.querySelector('.views').removeAttribute('aria-busy')
    }
  }

  $('problem').querySelector('button').onclick = load
  $('empty').querySelector('button').onclick = () => {
    form.days.value = '14'
    form.context.value = form.version.value = ''
    if (!chosen) form.marked.checked = false
    load()
  }
  form.onchange = event => {
    if (event.target === form.marked) chosen = true
    // With another period or version there may be other players again.
    else if (!chosen) form.marked.checked = false
    load()
  }
  form.onsubmit = event => event.preventDefault()
  const layers = root.querySelectorAll('[data-layer]')
  layers.forEach(button => button.onclick = () => {
    layers.forEach(other => other.setAttribute('aria-pressed', other === button))
    layer = button.dataset.layer
    load()
  })
  root.querySelectorAll('[data-zoom]').forEach(button => button.onclick = () => ({
    nearer:() => map.zoom(.6), further:() => map.zoom(1.7), data:() => map.showData(), world:() => { map.moved = true; map.showWorld() }
  })[button.dataset.zoom]())
  addEventListener('hashchange', load)
  load()
  return () => {
    round++
    removeEventListener('hashchange', load)
    map?.close()
    dungeons.close()
  }
}
