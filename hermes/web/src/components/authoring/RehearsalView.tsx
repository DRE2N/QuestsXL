import { useState } from 'react';
import { Button, NumberInput, Select, Text, TextInput } from '@mantine/core';
import { IconDice5, IconPlayerPlay } from '@tabler/icons-react';
import { api } from '../../api/client';
import type { QxlDocument, Selection } from '../../api/types';
import type { Names } from '../../model/describe';
import { LiveRun } from '../events/LiveRun';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';
import { ask, errorText, useDraft, useKept } from './draft';
import './authoring.css';

const PARTIES = [{ value: '1', label: 'One player' }, { value: '3', label: 'Three players' }, { value: '5', label: 'Five players' }, { value: '10', label: 'Ten players' }, { value: '25', label: 'A crowd (25)' }];

export type Place = { center: string; seed: string };

/** Plays the draft in the game. Nothing that happens there stays. */
export function RehearsalView({ doc, names, place, onSelect }: {
  doc: QxlDocument; names: Names; place?: Place; onSelect: (selection: Selection) => void;
}) {
  const { draft } = useDraft();
  const game = useInGame();
  const [party, setParty] = useKept('rehearsal.party', 3);
  const [level, setLevel] = useKept('payout.level', 5);
  const [stage, setStage] = useState<string | null>(null);
  const [seed, setSeed] = useState(place?.seed ?? '1');
  const [run, setRun] = useState<{ id: string; note: string; yaml: string }>();
  const [starting, setStarting] = useState(false);
  const [error, setError] = useState('');
  const start = async (from: string | null = stage, withSeed = seed) => {
    if (!draft) return;
    setStarting(true);
    setError('');
    try {
      const { id, note } = await ask<{ id: string; note: string }>('rehearsal', { ...draft, players: party, level, seed: withSeed, center: place?.center ?? '', ...(from == null ? {} : { stage: Number(from) }) });
      setRun({ id, note, yaml: draft.yaml });
    } catch (failure) {
      setError(errorText(failure));
    } finally {
      setStarting(false);
    }
  };
  const stop = async () => {
    try {
      await api('/api/authoring/rehearsal', { method: 'DELETE' });
    } catch (failure) {
      setError(errorText(failure));
    }
  };
  return (
    <div className="authoring">
      <Text size="sm" c="dimmed" maw={620}>Plays what is in the editor, also without publishing it. Nobody gets rewards, and items, money, regions and the war stay as they are.</Text>
      <div className="authoringTools">
        <Select label="As hard as for" size="xs" w={150} allowDeselect={false} data={PARTIES.some(({ value }) => value === String(party)) ? PARTIES : [...PARTIES, { value: String(party), label: `${party} players` }]} value={String(party)} onChange={(next) => next && setParty(Number(next))} />
        {draft?.type === 'incidents' && <NumberInput label="Level" size="xs" w={80} min={1} max={100} allowDecimal={false} value={level} onChange={(next) => typeof next === 'number' && setLevel(next)} />}
        {doc.stages.length > 1 && <Select label="From" size="xs" w={130} clearable placeholder="The start" data={doc.stages.map(({ id }) => ({ value: id, label: `Stage ${id}` }))} value={stage} onChange={setStage} />}
        <TextInput label="Seed" size="xs" w={130} value={seed} error={/^-?\d{1,18}$/.test(seed) ? undefined : 'A whole number'} onChange={(event) => setSeed(event.currentTarget.value.trim())}
          rightSection={<button type="button" className="iconButton" aria-label="Another seed" title="Another seed" onClick={() => setSeed(String(Math.floor(Math.random() * 1_000_000)))}><IconDice5 size={16} /></button>} />
        <Button size="xs" leftSection={<IconPlayerPlay size={15} />} loading={starting} disabled={!game.online || !/^-?\d{1,18}$/.test(seed)} title={game.online ? undefined : JOIN_FIRST} onClick={() => void start()}>{run ? 'Start again' : 'Start in game'}</Button>
      </div>
      {!game.online && <Text size="sm" c="dimmed">{JOIN_FIRST}.</Text>}
      {error && <p className="editProblem error" role="alert">{error}</p>}
      {run && run.yaml !== draft?.yaml && <Text size="sm" c="dimmed">You changed something since this started. Start again to play the new version.</Text>}
      {run && <LiveRun key={run.id} eventId={run.id} doc={doc} names={names} note={run.note} onStop={stop} onSelect={onSelect}
        actions={(snapshot) => snapshot.stage != null && Number(snapshot.stage) >= 0 && <Button size="xs" variant="light" loading={starting} onClick={() => { setStage(String(snapshot.stage)); void start(String(snapshot.stage)); }}>Play stage {snapshot.stage} again</Button>} />}
    </div>
  );
}
