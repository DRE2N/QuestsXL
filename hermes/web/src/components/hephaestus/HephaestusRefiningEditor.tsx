import { ActionIcon, Group, NumberInput, Table, TagsInput } from '@mantine/core';
import { IconTrash } from '@tabler/icons-react';
import type { AssetCatalog } from '../../api/types';
import { asRecord } from '../../lib/values';
import { AddButton, Card, type FieldChange } from '../editor/EditorFrame';
import { AssetSelect, assetChoices } from '../fields/AssetSelect';
import { craftingItems } from './HephaestusWorkspace';

type Props = { data: Record<string, any>; disabled: boolean; assets: AssetCatalog; onFieldChange: FieldChange };
const DEFAULT_BLOCK = 'minecraft:smithing_table';
const COLORS = [{ id: 'red', label: 'Red shards' }, { id: 'blue', label: 'Blue shards' }, { id: 'green', label: 'Green shards' }];

/** Reinforcing gear and working with orbs. Mirrors RefiningConfig.validate. */
export function HephaestusRefiningEditor({ data, disabled, assets, onFieldChange }: Props) {
  const reinforcing = asRecord(data.reinforcing);
  const orbs = asRecord(data.orbs);
  const merge = asRecord(orbs.merge);
  const reroll = asRecord(orbs.reroll);
  const steps: number[] = Array.isArray(reinforcing.steps) ? reinforcing.steps.map(Number) : [];
  const materials = asRecord(reinforcing.materials);
  const price = { base: Number(asRecord(reinforcing.price).base ?? 10), perLevel: Number(asRecord(reinforcing.price).perLevel ?? 2) };
  const levels = Object.keys(materials).map(Number).sort((left, right) => left - right);
  const jobs = asRecord(reinforcing.jobs);
  const items = craftingItems(assets);
  const jobChoices = assetChoices(assets.hephaestusJobs ?? []);
  const tags = [...new Set(assets.items.flatMap((item) => item.tags ?? []))].sort();
  const setGear = (fields: Record<string, unknown>) => onFieldChange('reinforcing', { ...reinforcing, ...fields });
  const setOrbs = (fields: Record<string, unknown>) => onFieldChange('orbs', { ...orbs, ...fields });
  const whole = (label: string, value: unknown, min: number, change: (value: number) => void, description?: string) => (
    <NumberInput label={label} description={description} min={min} allowDecimal={false} value={Number(value ?? min)} disabled={disabled} onChange={(next) => change(Math.max(min, Number(next || 0)))} />
  );
  return (
    <>
      <Card title="Block">
        <AssetSelect label="Block that opens the window" hint="Smiths and goldsmiths right-click it. Do not use the workbench of a job." choices={assetChoices(assets.materials)} value={data.block ?? DEFAULT_BLOCK} disabled={disabled} onChange={(block) => onFieldChange('block', block || DEFAULT_BLOCK)} />
      </Card>
      <Card title="Reinforcing" hint={`An item takes ${steps.reduce((sum, ingots) => sum + ingots, 0)} ingots to the last step and then has ${Math.round(steps.length * Number(reinforcing.bonusPerStep ?? 0) * 100)} % more base stats.`}>
        <div className="fieldRow">
          <NumberInput label="Base stats for each step" suffix=" %" min={1} max={25} value={Math.round(Number(reinforcing.bonusPerStep ?? 0) * 100)} disabled={disabled} onChange={(value) => setGear({ bonusPerStep: Number(value || 1) / 100 })} />
          {whole('Orb limit for each step', reinforcing.orbLevelsPerStep ?? 2, 0, (orbLevelsPerStep) => setGear({ orbLevelsPerStep }), 'Levels above the item that its orbs may have.')}
          {whole('Job experience for each ingot', reinforcing.experience, 0, (experience) => setGear({ experience }))}
        </div>
        <Group align="end">
          {steps.map((ingots, index) => <NumberInput key={index} w={90} label={`Step +${index + 1}`} min={1} max={256} allowDecimal={false} value={ingots} disabled={disabled} onChange={(value) => setGear({ steps: steps.map((old, other) => other === index ? Math.max(1, Number(value || 1)) : old) })} />)}
          {!disabled && steps.length > 1 && <ActionIcon variant="subtle" color="red" aria-label="Remove the last step" onClick={() => setGear({ steps: steps.slice(0, -1) })}><IconTrash size={16} /></ActionIcon>}
          {steps.length < 10 && <AddButton disabled={disabled} onClick={() => setGear({ steps: [...steps, (steps.at(-1) ?? 0) + 2] })}>Step</AddButton>}
        </Group>
      </Card>
      <Card title="Price" hint={`The second step costs twice as much as the first, the third three times as much. An item of level 20 costs ${Math.round(price.base + price.perLevel * 20)} herone for the first step and ${Math.round((price.base + price.perLevel * 20) * steps.length * (steps.length + 1) / 2)} for all of them.`}>
        <div className="fieldRow">
          <NumberInput label="First step" description="Every item costs at least this much." suffix=" herone" min={0} value={price.base} disabled={disabled} onChange={(value) => setGear({ price: { ...asRecord(reinforcing.price), base: Number(value || 0) } })} />
          <NumberInput label="More for each item level" description="Makes better gear more expensive." suffix=" herone" min={0} step={0.5} value={price.perLevel} disabled={disabled} onChange={(value) => setGear({ price: { ...asRecord(reinforcing.price), perLevel: Number(value || 0) } })} />
        </div>
      </Card>
      <Card title="Material" hint="Which ingot an item takes, by its level.">
        <Table>
          <Table.Tbody>{levels.map((level) => (
            <Table.Tr key={level}>
              <Table.Td w={130}>From level {level}</Table.Td>
              <Table.Td><AssetSelect hideLabel label="Material" choices={items} value={materials[level]} disabled={disabled} onChange={(item) => setGear({ materials: { ...materials, [level]: item || '' } })} /></Table.Td>
              <Table.Td w={50}>{!disabled && <ActionIcon variant="subtle" color="red" aria-label={`Remove the material from level ${level}`} onClick={() => setGear({ materials: Object.fromEntries(Object.entries(materials).filter(([key]) => Number(key) !== level)) })}><IconTrash size={16} /></ActionIcon>}</Table.Td>
            </Table.Tr>
          ))}</Table.Tbody>
        </Table>
        <AddButton disabled={disabled} onClick={() => setGear({ materials: { ...materials, [(levels.at(-1) ?? -9) + 10]: '' } })}>Material</AddButton>
      </Card>
      <Card title="Jobs" hint="A job can reinforce items that have one of its tags.">
        {Object.entries(jobs).map(([job, value]) => <TagsInput key={job} label={jobChoices.find((choice) => choice.value === job)?.label ?? job} data={tags} value={Array.isArray(value) ? value.map(String) : []} disabled={disabled} onChange={(next) => setGear({ jobs: next.length > 0 ? { ...jobs, [job]: next } : Object.fromEntries(Object.entries(jobs).filter(([key]) => key !== job)) })} />)}
        {!disabled && <AssetSelect label="Add a job" choices={jobChoices.filter((choice) => !(choice.value in jobs))} value="" disabled={disabled} onChange={(job) => job && setGear({ jobs: { ...jobs, [job]: ['equipment.weapon'] } })} />}
      </Card>
      <Card title="Orbs">
        <AssetSelect label="Job that works with orbs" choices={jobChoices} value={orbs.job} disabled={disabled} onChange={(job) => setOrbs({ job: job || '' })} />
        <div className="fieldRow">
          {COLORS.map(({ id, label }) => <AssetSelect key={id} label={label} choices={items} value={asRecord(orbs.shards)[id]} disabled={disabled} onChange={(item) => setOrbs({ shards: { ...asRecord(orbs.shards), [id]: item || '' } })} />)}
        </div>
      </Card>
      <Card title="Merging" hint="Equal orbs become one of a higher level.">
        <div className="fieldRow">
          {whole('Orbs', merge.orbs, 2, (value) => setOrbs({ merge: { ...merge, orbs: value } }))}
          {whole('Shards', merge.shards, 0, (value) => setOrbs({ merge: { ...merge, shards: value } }))}
          {whole('Levels gained', merge.levels, 1, (value) => setOrbs({ merge: { ...merge, levels: value } }))}
          {whole('Highest level', merge.maxLevel, 1, (value) => setOrbs({ merge: { ...merge, maxLevel: value } }))}
          {whole('Job experience', merge.experience, 0, (value) => setOrbs({ merge: { ...merge, experience: value } }))}
        </div>
      </Card>
      <Card title="Converting" hint="An orb becomes a random other one of the same color and level.">
        <div className="fieldRow">
          {whole('Shards', reroll.shards, 0, (value) => setOrbs({ reroll: { ...reroll, shards: value } }))}
          {whole('Job experience', reroll.experience, 0, (value) => setOrbs({ reroll: { ...reroll, experience: value } }))}
        </div>
      </Card>
    </>
  );
}

export function validateRefining(data: Record<string, any>): string[] {
  const problems: string[] = [];
  const reinforcing = asRecord(data.reinforcing);
  const orbs = asRecord(data.orbs);
  const steps = Array.isArray(reinforcing.steps) ? reinforcing.steps.map(Number) : [];
  if (!/^minecraft:[a-z0-9_]+$/.test(String(data.block ?? DEFAULT_BLOCK))) problems.push('Choose the block that opens the reinforcing window.');
  if (!(Number(reinforcing.bonusPerStep) > 0) || Number(reinforcing.bonusPerStep) > 0.25) problems.push('Each step of reinforcing must give more than 0 % and at most 25 %.');
  const orbLevels = Number(reinforcing.orbLevelsPerStep ?? 2);
  if (!Number.isInteger(orbLevels) || orbLevels < 0 || orbLevels > 10) problems.push('Each step of reinforcing can raise the orb limit by 0 to 10 levels.');
  if (steps.length < 1 || steps.length > 10 || steps.some((ingots) => !Number.isInteger(ingots) || ingots < 1 || ingots > 256)) problems.push('Reinforcing needs 1 to 10 steps with 1 to 256 ingots each.');
  const materials = Object.entries(asRecord(reinforcing.materials));
  if (materials.length === 0) problems.push('Reinforcing needs a material.');
  for (const [level, item] of materials) if (!String(item ?? '').trim()) problems.push(`The material from level ${level} needs an item.`);
  const price = asRecord(reinforcing.price);
  if (Number(price.base ?? 0) < 0 || Number(price.perLevel ?? 0) < 0) problems.push('The price for reinforcing must not be negative.');
  if (!String(orbs.job ?? '').trim()) problems.push('Choose the job that works with orbs.');
  for (const [color, item] of Object.entries(asRecord(orbs.shards))) if (!String(item ?? '').trim()) problems.push(`The ${color} shards need an item.`);
  return problems;
}
