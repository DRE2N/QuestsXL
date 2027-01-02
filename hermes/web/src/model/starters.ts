import { stringify } from 'yaml';
import type { Catalog } from '../api/types';
import { emptyTitleSet } from './factionTitles';
import { mobClass } from './mobs';
import { WIKI, writeArticle } from './wiki';
import { idFromEditorPath, serializeQxlDocument, starterDoc } from './qxlDocument';

/** The first content of a new file of the given type. */
export function starterYaml(type: string, path: string, catalog: Catalog) {
  if (type === WIKI) return writeArticle({ parent: '', first: false, en: '', de: '' });
  if (type === 'aetherMobs') {
    const id = idFromEditorPath(path);
    return stringify({ class: mobClass({}), displayType: 'pig', instancable: false, name: { en: id, de: id } });
  }
  if (type === 'hephaestusItems') {
    const id = idFromEditorPath(path);
    return stringify({ key: `erethon:${id}`, baseItem: 'minecraft:stone', name: { en: id, de: id }, category: { en: 'Items', de: 'Items' }, flavour: { en: '', de: '' }, patch: '{\n  "DataVersion": 4438\n}' });
  }
  if (type === 'hephaestusUpgrades') {
    const id = idFromEditorPath(path);
    return stringify({ id, type: 'attribute_modifying', name: { en_us: id, de_de: id }, minimumLevel: 0, attributes: {} });
  }
  if (type === 'hephaestusJobs') {
    const id = path.includes('#') ? path.split('#').pop() || 'new_job' : idFromEditorPath(path);
    return stringify({ id, description: '', maxLevel: 100, block: 'minecraft:bedrock', translations: { 'name.en': id, 'name.de': id, 'description.en': '', 'description.de': '' }, properties: {} });
  }
  if (type === 'hephaestusVanillaRecipes') {
    return stringify({ type: 'shaped', result: { item: 'minecraft:stone', amount: 1 }, pattern: ['   ', '   ', '   '], ingredients: {} });
  }
  if (type === 'hephaestusJobRecipes') {
    const id = path.includes('#') ? path.split('#').pop() || 'new_recipe' : idFromEditorPath(path);
    return stringify({ id, displayName: id, jobId: '', requiredLevel: 0, baseExperience: 0, craftingTime: 100, minRarity: 'COMMON', discoverable: true, ingredients: {}, resultType: 'fixed', result: { itemId: 'minecraft:stone', amount: 1, itemLevel: 0, rarity: 'COMMON' } });
  }
  if (type === 'hephaestusShops') {
    const id = idFromEditorPath(path);
    return stringify({ name: id, items: {} });
  }
  if (type === 'dialogues') {
    return stringify({ sender: { en: 'Speaker', de: 'Sprecher' }, canStartFromNPC: true, stages: { 0: { id: 'greeting', messages: ['en=Hello.;de=Hallo.'], autoNext: false, options: [] } } });
  }
  if (type === 'hecateClasses') {
    const id = idFromEditorPath(path);
    return stringify({ displayName: { en: id, de: id }, description: { en: '', de: '' }, defaultTraitline: '', color: '#ffffff', traitlines: [] });
  }
  if (type === 'hecateTraitlines') {
    return stringify({ class: '', displayName: { en: 'New Traitline', de: 'Neue Traitline' }, description: { en: [], de: [] }, energyColor: '#ffffff', energySymbol: '*', spells: [], defaultSpellSlots: [], innateTraits: [], armorTags: [], weaponTags: [], traitLine: {} });
  }
  if (type === 'spellbookSpells') {
    const id = idFromEditorPath(path);
    return stringify({ class: '', cooldown: 0, name: { en: id, de: id }, coefficients: {} });
  }
  if (type === 'spellbookTraits') {
    const id = idFromEditorPath(path);
    return stringify({ class: '', name: { en: id, de: id }, description: { en: [], de: [] } });
  }
  if (type === 'spellbookEffects') {
    const id = idFromEditorPath(path);
    return stringify({ class: '', name: { en: id, de: id }, description: { en: [], de: [] } });
  }
  if (type === 'factionsPalettes') {
    const id = idFromEditorPath(path);
    return stringify({ displayName: id, icon: 'STONE', resource: 'stone', unitsPerStack: 4, stackSize: 64, dailyFreeStacks: 8, heronesPerStack: 20, requiredBuilding: '', blocks: ['STONE'] });
  }
  if (type === 'factionsCampaign') {
    return stringify({
      nodes: { iron_mine: { displayName: 'Iron mine', icon: 'IRON_ORE', production: { iron: 8 }, palettes: [] } },
      effort: { goals: { weapons: 400, supplies: 600 }, tiers: [{ name: 'Mustered', factor: 1, chestCapacity: 250, nodeProduction: 0, upgradeDiscount: 0.05 }], dailyTownCap: 500, leaderFactor: 1.25 },
      tracks: { points: { kill: 10, capture: 25, escort: 20, raid: 30, donation: 1, project: 50, repair: 15 }, titles: {} },
      chronicle: { enabled: true, day: 'SUNDAY', hour: 20, discordChannelId: '' }
    });
  }
  if (type === 'aetherSpawns') {
    return stringify({ regions: {}, biomes: {} });
  }
  if (type === 'aetherCurves') {
    return stringify({
      attributeCurves: {
        max_health: { base: 330, growth: 0.2, exponent: 2.153 },
        advantage_physical: { base: 30, growth: 0.2, exponent: 1.877 },
        advantage_magical: { base: 30, growth: 0.2, exponent: 1.877 },
        resistance_physical: { base: 37, growth: 0.07, exponent: 2.215 },
        resistance_magical: { base: 37, growth: 0.07, exponent: 2.215 }
      },
      defaultRank: 'trash',
      ranks: {
        minion: { max_health: 0.3, advantage_physical: 0.5, advantage_magical: 0.5 },
        trash: { max_health: 1 },
        dungeon: { max_health: 1.35, advantage_physical: 1.1, advantage_magical: 1.1 },
        veteran: { max_health: 2.2, advantage_physical: 1.25, advantage_magical: 1.25 },
        elite: { max_health: 3.8, advantage_physical: 1.9, advantage_magical: 1.9, resistance_physical: 1.25, resistance_magical: 1.25 },
        boss: { max_health: 7.5, advantage_physical: 2.5, advantage_magical: 2.5, resistance_physical: 1.5, resistance_magical: 1.5 }
      }
    });
  }
  if (type === 'ariadneDungeons') {
    const id = idFromEditorPath(path);
    return stringify({
      name: { en: id, de: id }, level: 10, itemLevel: 10, maxPlayers: 4, floors: 1, chambersPerFloor: 6,
      hordes: { atOnce: [10, 12, 14], boonsPerChamber: 1, boonEvery: 0, soloShare: 0.35, soloStrength: 1, guardianHealthPerPlayer: 0.2, eliteHealthPerPlayer: 0.25 },
      creatures: {
        swarm: [{ id: 'Halls_Restless' }], rusher: [{ id: 'Halls_Hound' }],
        shooter: [{ id: 'Halls_Archer' }], bruiser: [{ id: 'Halls_Bulwark', size: 1.3, patterns: ['slam'] }],
        elite: [{ id: 'Halls_Executioner', size: 1.5, patterns: ['slam', 'charge', 'cross'] }],
        guardian: [{ id: 'Halls_Warden', health: 3.3, damage: 0.8, size: 1.4, patterns: ['slam', 'cross', 'rings', 'rain', 'charge'] }]
      },
      mixes: [{ swarm: 8, rusher: 3 }, { swarm: 7, shooter: 3, bruiser: 1 }],
      blocks: {
        floor: ['deepslate_tiles'], accent: ['polished_deepslate'], wall: ['deepslate_bricks'], ceiling: ['deepslate'], pillar: ['polished_blackstone_bricks'],
        cover: ['cobbled_deepslate'], light: ['ochre_froglight'], door: ['black_concrete']
      },
      minLevel: 5, difficulty: { levels: 5 }, hazards: { chance: 0.5 },
      handmade: { share: 0.5, chambers: [] }
    });
  }
  if (type === 'worldPoints') {
    return stringify({
      titles: [{ from: 0, name: { en: 'Newcomer', de: 'Neuankömmling' } }, { from: 5, name: { en: 'Wanderer', de: 'Wanderer' } }],
      watchtowers: {}, courses: {}
    });
  }
  if (type === 'ariadneTrials') {
    return stringify({ trials: { old_master: { dungeon: 'buried_halls', task: 'duel' } } });
  }
  if (type === 'incidents') {
    return stringify({ sites: [], recipes: {} });
  }
  if (type === 'factionsLiving') {
    return stringify({
      enabled: false,
      activeRegions: { minimum: 4, maximum: 6, playersPerRegion: 15 },
      threat: { risePerHour: 1, occupiedNeighbour: 0.5, leader: 0.5, completed: 8, failed: 4, contract: 3, leaderDefeated: 25, caravanArrived: 3, lostBattle: 10, caravanLoss: 0.1 },
      influence: { perPlayer: 0.5, maximumPerIncident: 2, homeShare: 60, driftPerDay: 2, tolerated: 25, present: 35, dominant: 50, presentBonus: 0.1, dominantSupplies: 5 },
      incidents: { radius: 64, chance: 0.1, perRegion: 2, cooldownMinutes: 20, contractCooldownMinutes: 3, sitesPerRegion: 6 },
      hotspot: { enabled: true, everyMinutes: 60, arrivalMinutes: 10, openMinutes: 35, bonus: 0.5 },
      contracts: { enabled: true, home: 3, foreign: 2, solo: 2, group: 1, groupBonus: 0.5, bands: [{ from: 1, to: 20, xp: 25, supplies: 1, items: {} }] },
      leaders: { maximumPerAlliance: 2, chance: 0.35, moveDays: 2, finaleAfterMoves: 3, finaleEvent: '' },
      friends: ['Arvis_Village_Villager'],
      themes: { bandits: { name: { en: 'Bandits', de: 'Banditen' }, minLevel: 1, maxLevel: 10, enemies: ['Bandit_Sword'], archers: [], leaders: ['Bandit_Leader'], names: ['Rudger'], epithets: [{ en: 'Redhand', de: 'Rothand' }] } }
    });
  }
  if (type === 'hecateTrials') {
    return stringify({
      trials: { old_master: { name: { en: 'The Old Master', de: 'Der alte Meister' }, hint: { en: 'Beat an old master of your discipline in a duel.', de: 'Besiege einen alten Meister deiner Disziplin im Duell.' } } }
    });
  }
  if (type === 'hecateTravelLooks') {
    return stringify({
      looks: { chestnut: { kind: 'HORSE', name: { en: 'Chestnut', de: 'Fuchs' }, free: true, color: 'CHESTNUT', style: 'NONE' } }
    });
  }
  if (type === 'hecateMasteries') {
    return stringify({
      enabled: false, xpPerPoint: 2000, defaultTrack: 'erethon',
      tracks: { erethon: { name: { en: 'Erethon', de: 'Erethon' }, worlds: ['Erethon'] } },
      masteries: {},
      windStep: { cooldownTicks: 60, forward: 0.6, lift: 0.75 },
      glider: { minHeight: 6 },
      mount: { speed: 0.3, jump: 0.7, slowSecondsOnHit: 3, blockedWorlds: [] }
    });
  }
  if (type === 'hecateCombat') {
    return stringify({
      dodge: { enabled: true, key: 'SNEAK', doubleTapMillis: 300, endurance: { max: 100, regenPerSecond: 6 }, cost: 50, evadeTicks: 12, cooldownTicks: 8, strength: 1, lift: 0.2 },
      ultimate: { windupTicks: 10, cooldownSeconds: 60, telegraphRadius: 32, interruptOnHardCC: true },
      flow: { inputBufferMillis: 250, swingCancel: true, swingCancelGapTicks: 40, swingCancelWindowTicks: 20 },
      feel: { hitStop: true, slowMotion: true, confirmSounds: true, aimStep: 1.5, aimTurnDegrees: 15, rewindMillis: 150, windupDodgeCost: 0.5, finisherBonus: 0.3, finisherBonusPlayers: 0.15, airHolds: 6, airHoldsPlayers: 2 }
    });
  }
  if (type === 'factionsEconomy') {
    return stringify({
      offlineSafe: true,
      upkeep: { enabled: false, freeRegions: 3, heronePerRegion: 25, growth: 1.3, unpaidProductionPenalty: 0.25 },
      memberView: true,
      deliveryBatch: 64,
      deliveries: { GRAIN: { item: 'WHEAT', itemsPerUnit: 1 }, WOOD: { item: 'OAK_LOG', itemsPerUnit: 16 } },
      townContracts: { enabled: true, perTown: 5, days: 7, maximumUnits: 1000, maximumPerUnit: 20 },
      projects: {
        enabled: true, days: 14, serviceDays: 7, minimumUnits: 200, minimumShare: 0.05,
        services: {
          kitchen: { name: { en: 'Public kitchen', de: 'Volksküche' }, icon: 'CAMPFIRE', effect: 'FOOD', radius: 16 },
          way_station: { name: { en: 'Way station', de: 'Wegstation' }, icon: 'LEATHER_BOOTS', effect: 'SPEED', strength: 15, minutes: 15, radius: 16 }
        }
      },
      disbanding: { enabled: false, inactiveDays: 21, minimumUpkeep: 25, escalationPerWeek: 0.5, protectionDays: 14, ruinDays: 90, renature: true }
    });
  }
  if (type === 'factionsQuarter') {
    return stringify({ enabled: false, world: 'Erethon', pos1: { x: 0, y: 60, z: 0 }, pos2: { x: 63, y: 120, z: 63 }, builders: 'MEMBERS', baseSchematic: '' });
  }
  if (type === 'factionsHome') {
    return stringify({
      enabled: true,
      hearth: { restSeconds: 12, radius: 5, furnishingRadius: 10, refillHunger: true },
      rested: {
        baseMinutes: 30, maxMinutes: 60, minutesPerFurnishing: 3, minutesPerCompanion: 5, maxCompanions: 4, recovery: 1.5,
        experiencePerMinute: 10, experienceBonus: 0.5, digSpeed: 0.15, noHunger: true
      },
      furnishings: { bed: { name: { en: 'Bed', de: 'Bett' }, blocks: ['*_bed'] } },
      residents: {}
    });
  }
  if (type === 'factionsCharters') {
    return stringify({
      enabled: true,
      cooldownDays: 7,
      charters: {
        granary: { name: { en: 'Granary', de: 'Kornkammer' }, description: { en: 'More food.', de: 'Mehr Nahrung.' }, icon: 'HAY_BLOCK', production: { GRAIN: 0.25 } }
      }
    });
  }
  if (type === 'factionsLandsturm') {
    return stringify({
      enabled: true, checkSeconds: 30, ratio: 1.5, minAttackers: 4, playersPerMilitia: 2, maxMilitiaPerRegion: 6, militiaHealthMultiplier: 0.75,
      mercenaries: { enabled: false, minLevel: 20, maxPerAlliance: 5, wageHerone: 500, weaponsCost: 10, outnumberedOnly: true }
    });
  }
  if (type === 'factionsMetas') {
    return stringify({ enabled: true, announceMinutes: 10, skipWarNights: true, metas: {} });
  }
  if (type === 'factionsGear') {
    return stringify({ enabled: true, baselineItemLevel: 20, liftLowerGear: true, capOrbs: true, equalStats: true });
  }
  if (type === 'factionsHunger') {
    return stringify({ rate: 0.25, offInWarZones: true });
  }
  if (type === 'factionsTitles') {
    return stringify({ alliances: { default: emptyTitleSet() } });
  }
  if (type === 'factionsPopulation') {
    return stringify({
      activeDays: 14,
      minActivePlayers: 10,
      dominantShare: 0.4,
      recruit: { days: 14, vaultBonus: 0.5, commands: [] }
    });
  }
  if (type === 'factionsEdicts') {
    return stringify({
      edictsPerReign: 2,
      pollHours: 24,
      revenge: { upgradeDiscount: 0.15 },
      edicts: {
        legacy: { name: { en: 'Legacy', de: 'Vermächtnis' }, description: { en: 'Cosmetic, always in force.', de: 'Kosmetisch, immer in Kraft.' }, icon: 'WHITE_BANNER', effect: 'COSMETIC', target: 'EMPEROR', value: 0, always: true }
      }
    });
  }
  if (type === 'factionsScoring') {
    return stringify({
      capture: { camp: 10, tower: 20, castle: 30, fortress: 40, capital: 80, leaderBounty: 0.25 },
      defense: { kill: 3, repair: 2, hold: 10, holdMinProgress: 0.25 },
      upgrade: { perLevel: 5 },
      holding: { factor: 0.5 },
      kills: { openField: 1, repeatVictimMinutes: 30, repeatFactor: 0.5 }
    });
  }
  if (type === 'factionsObjectives') {
    return stringify({
      capture: { seconds: { camp: 30, tower: 60, castle: 120, fortress: 300, capital: 600 }, extraPlayerSpeed: 0.1, maxSpeed: 2, protectionMinutes: 5 },
      gates: { strength: { camp: 120, tower: 180, castle: 480, fortress: 720, capital: 900 }, repairPerSecond: 3, strengthPerSupply: 6, repairDelaySeconds: 10 },
      crystals: { strength: { camp: 180, tower: 240, castle: 420, fortress: 600, capital: 900 }, siegeMinutes: 25, chargeShare: 0.34, carrierMinutes: 4, carrierMinDistance: 45, carrierMaxDistance: 100 },
      walls: { repairPerSecond: 5 },
      explosives: { gateDamage: 25, cooldownSeconds: 20 }
    });
  }
  if (type === 'factionsLogistics') {
    return stringify({
      muster: { dispatchIntervalMinutes: 30, minCargoPerCaravan: 10, maxCargoPerCaravan: 200, shareOptions: [0, 10, 25, 50] },
      caravan: { blocksPerMinute: 120, health: 400, strongerCaravansHealthBonus: 0.5 },
      raid: { lootShare: 0.3, warScore: 5 },
      escort: { radius: 24, warScore: 2 },
      camps: { supplies: 40, intervalMinutes: 10 },
      warChest: { capacity: 3000, dailyPlayerCap: 200, disbandedTownShare: 1 }
    });
  }
  if (type === 'factionsWarUpgrades') {
    const levels = (cost: Record<string, number>) => ({ levels: { 1: cost } });
    return stringify({
      depotCapacity: { CAMP: 250, TOWER: 500, CASTLE: 700, FORTRESS: 800, CAPITAL: 1200 },
      supplyRations: ['bread', 'meat', 'cheese', 'fish', 'beer'],
      upgrades: {
        POINT_VALUE: levels({ herone: 500 }),
        CRYSTAL_CAPACITY: levels({ supplies: 60, mithril: 5 }),
        CRYSTAL_RECHARGE: levels({ supplies: 60, mithril: 5 }),
        GATE_STRENGTH: levels({ supplies: 40, wood: 150 }),
        REPAIR_RATE: levels({ stone: 200, wood: 100 }),
        OBJECTIVE_GUARDS: levels({ weapons: 40, armor: 20, herone: 100 }),
        WAYPOINT: levels({ bricks: 150, supplies: 80, herone: 500 })
      }
    });
  }
  return serializeQxlDocument(starterDoc(type), catalog);
}

