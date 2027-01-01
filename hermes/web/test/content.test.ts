import { describe, expect, test } from 'bun:test';
import { parse } from 'yaml';
import { bendThrough, bonusValue, bonusesFromTable, readBonus, writeBonus } from '../src/lib/levelBonus';
import { parseLocationValue, readCoordinate, writeCoordinate } from '../src/lib/locations';
import { readTranslation, writeTranslation } from '../src/lib/translations';
import { fileFinder, searchIndex, treeRows } from '../src/model/contentIndex';
import { freeId, idFromName, replaceOwnId, setName } from '../src/model/copyContent';
import { TEMPLATES } from '../src/model/templates';

describe('texts and places', () => {
  test('keeps both languages in every form', () => {
    expect(readTranslation('en=<red>Hi; there; de=Hallo')).toEqual({ en: '<red>Hi; there', de: 'Hallo' });
    expect(readTranslation({ en_us: ['a', 'b'], de_de: 'c' })).toEqual({ en: 'a\nb', de: 'c' });
    expect(readTranslation('Plain')).toEqual({ en: '', de: '', any: 'Plain' });
    expect(writeTranslation({ en: 'Hi', de: 'Hallo' })).toBe('en=Hi; de=Hallo');
  });

  test('reads all forms of a location', () => {
    expect(parseLocationValue('x=1; y=~2; z=3; world=Erethon')).toEqual({ x: 1, y: '~2', z: 3, world: 'Erethon' });
    expect(parseLocationValue('1 2 3')).toEqual({ x: 1, y: 2, z: 3 });
    expect(writeCoordinate(readCoordinate('~-4.5'))).toBe('~-4.5');
    expect(writeCoordinate(readCoordinate(7))).toBe(7);
  });
});

describe('level bonuses', () => {
  const table = Object.fromEntries(Array.from({ length: 20 }, (_, index) => [index + 1, { attributes: { attack_speed: index === 0 ? -2 : 0, stat_cdr: (index + 1) % 5 === 0 ? 5 : 0, max_health: 3 } }]));

  test('turns the table into curves without changing a level', () => {
    const curves = bonusesFromTable(table, new Set(['max_health']));
    expect(curves.map(({ attribute, bonus, off }) => [attribute, writeBonus(bonus), off])).toEqual([['attack_speed', -2, 0], ['stat_cdr', { from: 0, to: 20, every: 5 }, 0]]);
  });

  test('bends through a value and keeps both ends', () => {
    const bent = bendThrough({ from: 0, to: 100, bend: 1, every: 1 }, 20);
    expect(bonusValue(bent, 10)).toBeCloseTo(20, 0);
    expect([bonusValue(bent, 1), bonusValue(bent, 20)]).toEqual([0, 100]);
    expect(readBonus({ from: 1 })).toBeNull();
  });
});

describe('files', () => {
  const file = (path: string, name?: string) => ({ type: 'events', path, id: path.split('/').at(-1)!.replace('.yml', ''), name });
  const files = [file('Lv10/Bandits.yml', 'en=Bandit camp; de=Banditenlager'), file('Lv2/Rats.yml'), file('Lv2/deep/only/Cave.yml'), file('Root.yml')];

  test('groups files by folder', () => {
    expect(treeRows(files, (folder) => folder === 'Lv2').map((row) => row.kind === 'folder' ? `${row.depth} ${row.label} (${row.count})` : `${row.depth} ${row.item.id}`))
      .toEqual(['0 Lv2 (2)', '1 deep / only (1)', '1 Rats', '0 Lv10 (1)', '0 Root']);
  });

  test('finds files by their name in both languages and by ID', () => {
    expect(searchIndex(files, 'banditenlager').map(({ id }) => id)).toEqual(['Bandits']);
    expect(searchIndex(files, 'rat').map(({ id }) => id)).toEqual(['Rats']);
    expect(searchIndex(files, 'nothing here')).toEqual([]);
  });

  test('gives a copy its own ID and name', () => {
    const yaml = 'key: erethon:old_sword\nname: {en: Old, de: Alt} # keep\nevent: old_sword\ntext: old_sword is old\nother: old_sword_2\n';
    const copy = setName(replaceOwnId(yaml, 'old_sword', 'new_sword'), 'New', 'Neu');
    expect(parse(copy)).toEqual({ key: 'erethon:new_sword', name: { en: 'New', de: 'Neu' }, event: 'new_sword', text: 'old_sword is old', other: 'old_sword_2' });
    expect(copy).toContain('# keep');
    expect(idFromName("The Miller's Überfall!")).toBe('The_Millers_Ueberfall');
    expect(freeId('Rats', ['rats', 'Rats_2'])).toBe('Rats_3');
  });

  test('every template makes a complete file', () => {
    for (const [type, templates] of Object.entries(TEMPLATES)) for (const template of templates) {
      const answers = Object.fromEntries(template.questions.map(({ id, kind, value }) => [id, value ?? (kind === 'number' ? 1 : `some_${id}`)]));
      const text = template.build('some_id', 'Some name', answers, {});
      const content = parse(text);
      expect(text).toContain(type === 'interactions' ? 'some_id:' : 'Some name');
      if (type === 'interactions') expect(content.some_id.objectives.length).toBeGreaterThan(0);
      else if (type === 'hephaestusItems') expect(JSON.parse(content.patch)['minecraft:custom_data']).toContain(content.key);
      else if (type === 'aetherMobs') expect(content.ai.goals.length).toBeGreaterThan(0);
      else if (type === 'factionsBuildings') expect(Object.keys(content.effects).length).toBeGreaterThan(0);
      else expect(content.stages.length).toBeGreaterThan(0);
      expect(text).not.toMatch(/undefined|NaN|\[object|&a1/);
    }
  });
});

test('files are found by the ID that other content uses', () => {
  const find = fileFinder([{ type: 'hephaestusItems', path: 'ores/iron_ingot.yml', id: 'iron_ingot' }, { type: 'aetherMobs', path: 'den/Den_Mother.yml', id: 'Den_Mother' }]);
  expect([find('hephaestusItems', 'erethon:iron_ingot'), find('aetherMobs', 'den_mother')]).toEqual(['ores/iron_ingot.yml', 'den/Den_Mother.yml']);
  expect([find('aetherMobs', 'iron_ingot'), find('hephaestusItems', 'minecraft:iron_ingot')]).toEqual([undefined, undefined]);
});
