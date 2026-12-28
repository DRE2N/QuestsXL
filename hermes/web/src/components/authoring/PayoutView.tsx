import { useState } from 'react';
import { Alert, Badge, NumberInput, Text } from '@mantine/core';
import { IconHelpCircle } from '@tabler/icons-react';
import { amount, levelShare, payText, spread, type Matches, type Receipt, type ReceiptLine } from '../../model/authoring';
import { useDraft, useDraftAnswer, useKept } from './draft';
import './authoring.css';

const GROUPS: Array<{ certainty: ReceiptLine['certainty']; title: string; hint: string }> = [
  { certainty: 'GUARANTEED', title: 'Always', hint: '' },
  { certainty: 'CONDITIONAL', title: 'Depends', hint: 'Only for some players, or only if something happens.' },
  { certainty: 'UNKNOWN', title: 'Unknown', hint: 'Decided in the game, so it is missing in the sums.' }
];

/** Who gets what out of the draft. */
export function PayoutView() {
  const { jump } = useDraft();
  const [level, setLevel] = useKept('payout.level', 5);
  const [players, setPlayers] = useKept('payout.players', 3);
  const [chosen, setChosen] = useState('group');
  const { result, error, pending } = useDraftAnswer<Receipt>('receipt', { level, players });
  const { result: matches } = useDraftAnswer<Matches>('matches');
  if (error && !result) return <Alert color="red" role="alert">{error}</Alert>;
  if (!result) return <Text c="dimmed">Adding it up…</Text>;
  const role = result.roles.find((each) => each.role === chosen) ?? result.roles[0];
  return (
    <div className="authoring" aria-busy={pending}>
      <div className="authoringTools">
        <NumberInput label="Level" size="xs" w={90} min={1} max={100} allowDecimal={false} value={level} onChange={(next) => typeof next === 'number' && setLevel(next)} />
        <NumberInput label="Players" size="xs" w={90} min={1} max={40} allowDecimal={false} value={players} onChange={(next) => typeof next === 'number' && setPlayers(next)} />
        <Text size="sm" c="dimmed">A level {result.level} player needs {amount(result.nextLevel)} XP for the next level.</Text>
      </div>
      {error && <Alert color="red" role="alert">{error}</Alert>}
      {result.roles.length === 0 && <Text c="dimmed">Nobody gets anything.</Text>}
      <div className="choices" role="group" aria-label="Who">
        {result.roles.map((each) => <button key={each.role} type="button" aria-pressed={each === role} className={each.paid ? '' : 'unpaid'} onClick={() => setChosen(each.role)}>
          <small>{each.name}</small><b>{payText(each)}</b>
          <small>{levelShare(each.total.usualExperience, result.nextLevel) || ' '}</small>
        </button>)}
      </div>
      {role && <>
        <dl className="payoutTotals">
          <div><dt>At least</dt><dd>{amount(role.total.experience)} XP · {amount(role.total.herone)} Herone</dd></div>
          <div><dt>Usually</dt><dd>{amount(role.total.usualExperience)} XP</dd></div>
          <div><dt>At most</dt><dd>{amount(role.total.mostExperience)} XP · {amount(role.total.mostHerone)} Herone</dd></div>
          <div><dt>Participation</dt><dd>{role.participation}</dd></div>
        </dl>
        {role.total.incomplete && <p className="unknownNote"><IconHelpCircle size={16} aria-hidden />Some of it is only decided in the game.</p>}
        {GROUPS.map(({ certainty, title, hint }) => {
          const lines = role.lines.filter((line) => line.certainty === certainty);
          return lines.length > 0 && <section key={certainty}>
            <h3>{title}{hint && <small>{hint}</small>}</h3>
            <ul className="payoutLines">{lines.map((line, index) => <li key={index}><button type="button" disabled={!line.path} onClick={() => jump(line.path)}>
              <span>{line.what}</span><b>{certainty === 'UNKNOWN' && line.most === 0 && line.herone === 0 ? '?' : lineText(line)}</b>
            </button></li>)}</ul>
          </section>;
        })}
      </>}
      {matches && matches.quests.length > 0 && <section>
        <h3>Counts for</h3>
        <ul className="payoutLines">{matches.quests.map((quest) => <li key={`${quest.event} ${quest.quest}`}><span>{quest.name || quest.quest}{quest.period && <small>{quest.period}</small>}</span><Change change={quest.change} /></li>)}</ul>
      </section>}
    </div>
  );
}

function lineText({ experience, most, herone }: ReceiptLine) {
  return [most > 0 && `${spread(experience, most)} XP`, herone > 0 && `${amount(herone)} Herone`].filter(Boolean).join(' · ');
}

export function Change({ change }: { change: string }) {
  if (change === 'added') return <Badge size="sm" color="green" variant="light">New</Badge>;
  return change === 'removed' ? <Badge size="sm" color="red" variant="light">No longer</Badge> : null;
}

/** The payout in one line next to what sets it. */
export function PayoutSummary() {
  const [level] = useKept('payout.level', 5);
  const [players] = useKept('payout.players', 3);
  const { result } = useDraftAnswer<Receipt>('receipt', { level, players }, { delay: 900 });
  const group = result?.roles.find(({ role }) => role === 'group') ?? result?.roles[0];
  if (!result || !group) return null;
  return <p className="payoutSummary"><span>Level {result.level}, {group.name.toLowerCase()}</span><b>{payText(group)}</b><small>{levelShare(group.total.usualExperience, result.nextLevel)}</small></p>;
}
