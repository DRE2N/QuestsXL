import { ActionIcon, Button, NumberInput, Select, Text } from '@mantine/core';
import { IconTrash } from '@tabler/icons-react';
import { asRecord } from '../../lib/values';
import { CommitInput } from '../fields/CommitInput';
import { Hint } from '../fields/FieldLabel';
import { filledName } from '../../model/filled';
import { PayoutSummary } from './PayoutView';

export const BUDGET = 'rewardBudget';
export const NEW_BUDGET = { size: 'event', herone: 100, shares: { 1: 40, 5: 100 } };
const SIZES = [{ value: 'none', label: 'No XP' }, { value: 'small', label: 'Small task' }, { value: 'side_quest', label: 'Side quest' }, { value: 'event', label: 'Event' }, { value: 'story_quest', label: 'Story quest' }, { value: 'dungeon', label: 'Dungeon' }];

/** The mistakes that the server would refuse. */
export function budgetProblems(value: unknown): string[] {
  const { size = 'none', herone = 0, shares } = asRecord(value);
  const problems: string[] = [];
  if (size === 'none' && !herone) problems.push('It is worth nothing. Give it a size or money.');
  const parts = Object.entries(asRecord(shares)).map(([from, percent]) => [Number(from), Number(percent)]).sort(([left], [right]) => left - right);
  if (parts.length === 0) problems.push('It needs at least one share.');
  parts.forEach(([from, percent], index) => { if (index > 0 && percent <= parts[index - 1][1]) problems.push(`The share from ${from} participation must be higher than the one before it.`); });
  return problems;
}

/** What the whole event is worth, and who gets how much of it. */
export function BudgetEditor({ value, disabled, onChange }: { value: unknown; disabled: boolean; onChange: (value: unknown) => void }) {
  if (value == null) return disabled ? null : <div className="budget">
    <header><b>Rewards</b><Hint text="A budget says what the whole event is worth. Players get a part of it for how much they took part, so the sum stays right." /></header>
    <Button size="xs" variant="light" onClick={() => onChange(NEW_BUDGET)}>Set a budget</Button>
  </div>;
  const budget = asRecord(value), shares = asRecord(budget.shares);
  const set = (fields: Record<string, unknown>) => onChange(Object.fromEntries(Object.entries({ ...budget, ...fields }).filter(([, entry]) => entry !== undefined)));
  const setShares = (entries: Array<[string, unknown]>) => set({ shares: Object.fromEntries(entries) });
  const rows = Object.entries(shares).sort(([left], [right]) => Number(left) - Number(right));
  return (
    <div className="budget">
      <header><b>Reward budget</b><Hint text="What the whole event is worth. Players get the highest share they reached. Rewards in the graph come on top." />
        <ActionIcon variant="subtle" size="lg" ml="auto" aria-label="Remove the budget" title="Remove the budget" disabled={disabled} onClick={() => onChange(undefined)}><IconTrash size={16} /></ActionIcon></header>
      <PayoutSummary />
      {budgetProblems(value).map((problem) => <p key={problem} className="editProblem error">{problem}</p>)}
      <div className="budgetRow">
        <Select label="XP" allowDeselect={false} data={SIZES} value={String(budget.size ?? 'none')} disabled={disabled} onChange={(size) => set({ size: size ?? 'none' })} />
        <NumberInput label="Herone" min={0} max={1000000} allowDecimal={false} value={Number(budget.herone ?? 0)} disabled={disabled} onChange={(next) => set({ herone: Number(next) || undefined })} />
        {!filledName(budget.level) && <NumberInput label="Level" placeholder="Of the player" min={1} allowDecimal={false} value={Number(budget.level) || ''} disabled={disabled} onChange={(next) => set({ level: Number(next) || undefined })} />}
      </div>
      <Text size="xs" c="dimmed">Participation a player needs, and the share for it</Text>
      {rows.map(([from, percent]) => <div key={from} className="budgetShare">
        <CommitInput label="" value={from} disabled={disabled} validate={(next) => !/^\d+$/.test(next) ? 'Must be a number' : next in shares ? 'Exists already' : undefined}
          onCommit={(next) => setShares(rows.map(([key, part]) => [key === from ? next : key, part]))} />
        <NumberInput aria-label={`Share from ${from} participation`} suffix=" %" min={1} max={100} allowDecimal={false} value={Number(percent)} disabled={disabled} onChange={(next) => next !== '' && setShares(rows.map(([key, part]) => [key, key === from ? Number(next) : part]))} />
        <ActionIcon variant="subtle" size="lg" color="red" aria-label={`Remove the share from ${from}`} disabled={disabled || rows.length === 1} onClick={() => setShares(rows.filter(([key]) => key !== from))}><IconTrash size={16} /></ActionIcon>
      </div>)}
      {!disabled && <Button size="compact-xs" variant="subtle" w="fit-content" onClick={() => setShares(withShare(rows))}>Add a share</Button>}
    </div>
  );
}

/** Adds a step above the others that gets everything. The highest one so far moves down to make room. */
export function withShare(rows: Array<[string, unknown]>): Array<[string, unknown]> {
  const [from, percent] = rows.at(-1) ?? ['0', 0];
  const before = Number(rows.at(-2)?.[1] ?? 0);
  const lower: Array<[string, unknown]> = Number(percent) < 100 ? rows : [...rows.slice(0, -1), [from, Math.max(before + 1, Math.round((before + 100) / 2))]];
  return [...lower, [String(Number(from) + 5), 100]];
}
