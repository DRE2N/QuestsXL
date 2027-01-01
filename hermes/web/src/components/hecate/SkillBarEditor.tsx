import { ActionIcon } from '@mantine/core';
import { IconArrowDown, IconArrowUp } from '@tabler/icons-react';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { AssetMultiSelect, AssetSelect, assetChoices } from '../fields/AssetSelect';

const SLOTS = 4;
/** The hotbar has eight places for skills, one is for the ultimate. */
const MOST_SLOTS = 7;
const KEYS = [{ id: 'RIGHT_CLICK', label: 'Right click' }, { id: 'LEFT_CLICK', label: 'Left click' }, { id: 'Q', label: 'Q' }];

/** The skills of a traitline by the key they are on. The unlock levels follow from the order. */
export function SkillBarEditor({ data, assets, disabled, onChange }: { data: Record<string, any>; assets: AssetCatalog; disabled: boolean; onChange: (fields: Record<string, unknown>) => void }) {
  const choices = assetChoices(assets.spellbookSpells);
  const slots: string[] = list(data.defaultSpellSlots);
  const ultimate = String(data.ultimate ?? '');
  const actions = asRecord(data.specialActionKeys);
  const onKeys = KEYS.map(({ id }) => String(asRecord(actions[id]).spell ?? '')).filter(Boolean);
  const placed = new Set([...slots, ultimate, ...onKeys]);
  const others = list(data.spells).filter((spell) => !placed.has(spell));
  const rows = Array.from({ length: Math.max(SLOTS, Math.min(slots.length + 1, MOST_SLOTS), slots.length) }, (_, index) => slots[index] ?? '');
  const spellsWith = (removed: string, added: string) => [...list(data.spells).filter((spell) => spell !== removed), ...(added && !list(data.spells).includes(added) ? [added] : [])];
  const save = (nextSlots: string[], nextUltimate: string, spells: string[]) => {
    // Hotbar slots cannot have a gap.
    const bar = nextSlots.filter(Boolean);
    onChange({
      spells, defaultSpellSlots: bar, ultimate: nextUltimate || undefined,
      spellUnlockLevels: Object.fromEntries([...bar.map((spell, index) => [spell, index + 1]), ...(nextUltimate ? [[nextUltimate, SLOTS + 1]] : [])])
    });
  };
  const setSlot = (index: number, spell: string) => save(rows.map((old, other) => other === index ? spell : old === spell ? '' : old), ultimate === spell ? '' : ultimate, spellsWith(rows[index], spell));
  const move = (index: number, by: number) => {
    const next = [...rows];
    [next[index], next[index + by]] = [next[index + by], next[index]];
    save(next, ultimate, list(data.spells));
  };
  return (
    <>
      <div className="skillBar">
        {rows.map((spell, index) => (
          <div key={index}>
            <span>Slot {index + 1}</span>
            <AssetSelect hideLabel opens="spellbookSpells" label={`Skill in slot ${index + 1}`} placeholder={index < SLOTS ? 'Choose a skill' : 'Add another skill'} choices={choices} value={spell} disabled={disabled} onChange={(next) => setSlot(index, next)} />
            <span style={{ display: 'flex' }}>
              <ActionIcon variant="subtle" aria-label={`Move slot ${index + 1} up`} disabled={disabled || !spell || index === 0} onClick={() => move(index, -1)}><IconArrowUp size={16} /></ActionIcon>
              <ActionIcon variant="subtle" aria-label={`Move slot ${index + 1} down`} disabled={disabled || !spell || !rows[index + 1]} onClick={() => move(index, 1)}><IconArrowDown size={16} /></ActionIcon>
            </span>
          </div>
        ))}
        <div><span>Ultimate</span><AssetSelect hideLabel opens="spellbookSpells" label="Ultimate" placeholder="Choose a skill" choices={choices} value={ultimate} disabled={disabled}
          onChange={(next) => save(slots.filter((spell) => spell !== next), next, spellsWith(ultimate, next))} /></div>
        {KEYS.filter(({ id }) => id === 'RIGHT_CLICK' || actions[id]).map(({ id, label }) => (
          <div key={id}><span>{label}</span><AssetSelect hideLabel opens="spellbookSpells" label={label} placeholder="Nothing" choices={choices} value={asRecord(actions[id]).spell} disabled={disabled}
            onChange={(next) => {
              const { [id]: old, ...rest } = actions;
              const keys = next ? { ...actions, [id]: { ...asRecord(old), spell: next } } : rest;
              onChange({ specialActionKeys: Object.keys(keys).length > 0 ? keys : undefined, spells: spellsWith(String(asRecord(old).spell ?? ''), next) });
            }} /></div>
        ))}
      </div>
      <AssetMultiSelect label="Other skills players can put on their bar" choices={choices.filter((choice) => !placed.has(choice.value))} value={others} disabled={disabled} placeholder="None"
        onChange={(next) => onChange({ spells: [...list(data.spells).filter((spell) => placed.has(spell)), ...next] })} />
    </>
  );
}

function list(value: unknown): string[] {
  return Array.isArray(value) ? value.map(String) : [];
}
