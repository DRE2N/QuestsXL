import { useEffect, useRef, useState } from 'react';
import { Button, SegmentedControl, Select, Tooltip } from '@mantine/core';
import { IconArrowsShuffle, IconPlayerPlay } from '@tabler/icons-react';
import { api } from '../../api/client';
import { JOIN_FIRST, useInGame } from '../ingame/InGame';
import { KINDS, LEVELS, REWARDS, ROLES, TRIALS, TWISTS, type ExampleChamber } from './dungeon';

const COLORS: Record<string, string> = { '#': '#3c4048', o: '#6b6257', ':': '#8a7a55', '.': '#23262c', x: '#d2574e', D: '#e0a94a', E: '#6fbf73', '*': '#ff8a3c', '^': '#b9c4d0', I: '#a78bd0', v: '#07080a' };
const LEGEND = [['E', 'Entrance'], ['D', 'Door'], ['x', 'Enemies arrive'], ['o', 'Rubble'], [':', 'Higher ground'], ['*', 'Barrel'], ['^', 'Spikes'], ['I', 'Loose pillar'], ['v', 'Pit']] as const;
const RARE = '*^Iv';

/** One possible run through the dungeon as it is right now, published or not. */
export function DungeonExample({ id, yaml, levels, most }: { id: string; yaml: string; levels: number; most: number }) {
  const [chosenLevel, setLevel] = useState(0);
  const level = Math.min(chosenLevel, levels);
  const [seed, setSeed] = useState(1);
  const [chosenPlayers, setPlayers] = useState('4');
  const players = String(Math.min(Number(chosenPlayers), most));
  const [chambers, setChambers] = useState<ExampleChamber[]>([]);
  const [chosen, setChosen] = useState(0);
  const [error, setError] = useState('');
  const [message, setMessage] = useState('');
  const game = useInGame();

  useEffect(() => {
    const controller = new AbortController();
    const timer = window.setTimeout(() => {
      api<ExampleChamber[]>('/api/dungeons/example', { method: 'POST', signal: controller.signal, body: JSON.stringify({ yaml, seed, players: Number(players), level }) })
        .then((next) => { if (!controller.signal.aborted) { setChambers(next); setError(''); } })
        .catch((exception: unknown) => { if (!controller.signal.aborted) setError(exception instanceof Error ? exception.message : String(exception)); });
    }, 250);
    return () => { window.clearTimeout(timer); controller.abort(); };
  }, [yaml, seed, players, level]);

  const play = async () => {
    try {
      await api('/api/dungeons/play', { method: 'POST', body: JSON.stringify({ id, yaml, level, seed, chamber: Math.max(0, Math.min(chosen, chambers.length - 1)) }) });
      setMessage(chosen > 0 ? 'Your run starts in this chamber, with the powers you would have by then. Write /dungeon leave to stop.' : 'Your run starts in the game. Write /dungeon leave to stop.');
    } catch (exception) {
      setMessage(exception instanceof Error ? exception.message : String(exception));
    }
  };
  const chamber = chambers[Math.min(chosen, chambers.length - 1)];
  return (
    <div className="dungeonExample">
      <div className="exampleTools">
        <Button size="compact-md" variant="light" leftSection={<IconArrowsShuffle size={16} />} onClick={() => { setSeed(seed + 1); setChosen(0); }}>Another example</Button>
        <SegmentedControl size="xs" aria-label="Players" data={Array.from({ length: most }, (_, index) => String(index + 1)).map((value) => ({ value, label: value === '1' ? '1 player' : value }))} value={players} onChange={setPlayers} />
        {levels > 0 && <Select size="xs" w={150} aria-label="Difficulty" allowDeselect={false} data={LEVELS.slice(0, levels + 1).map((label, value) => ({ value: String(value), label }))} value={String(level)} onChange={(value) => setLevel(Number(value))} />}
        <Tooltip label={JOIN_FIRST} disabled={game.online}>
          <Button size="compact-md" leftSection={<IconPlayerPlay size={16} />} disabled={!game.online || !game.canTeleport || !!error} onClick={() => void play()}>{chosen > 0 ? 'Play from here' : 'Play it'}</Button>
        </Tooltip>
        {message && <span role="status">{message}</span>}
      </div>
      {error && <p className="editorProblems">{error}</p>}
      {!error && chamber && <div className="exampleBody">
        <ol className="exampleRoute">
          {chambers.map((entry, index) => (
            <li key={index}>
              {(index === 0 || entry.floor !== chambers[index - 1].floor) && chambers.at(-1)!.floor > 0 && <b>Floor {entry.floor + 1}</b>}
              <button type="button" aria-current={index === chosen} data-kind={entry.kind} onClick={() => setChosen(index)}>
                {KINDS[entry.kind] ?? entry.kind}{entry.waves.length > 0 && <small>{total(entry)} enemies</small>}
              </button>
            </li>
          ))}
        </ol>
        <div>
          <ChamberMap rows={chamber.map} />
          <p className="exampleLegend">
            {LEGEND.filter(([sign]) => !RARE.includes(sign) || chamber.map.some((row) => row.includes(sign))).map(([sign, label]) => <span key={sign}><i style={{ background: COLORS[sign] }} />{label}</span>)}
          </p>
        </div>
        <div className="exampleFacts">
          <h3>{KINDS[chamber.kind] ?? chamber.kind}{chamber.name && `: ${chamber.name}`}</h3>
          {chamber.trial && <p>{TRIALS.find(({ value }) => value === chamber.trial)?.hint ?? chamber.trial}.</p>}
          {chamber.pieces.length > 0 && <p>Set pieces: {chamber.pieces.join(', ')}</p>}
          {chamber.waves.length > 0 && <>
            <p>{chamber.endless ? 'Enemies keep coming.' : `Waves of ${chamber.waves.join(', ')}.`} At most {chamber.atOnce} at once.</p>
            <ul>{ROLES.filter(({ id: role }) => chamber.enemies[role]).map(({ id: role, label }) => <li key={role}>{label}: {chamber.enemies[role]}</li>)}</ul>
            {chamber.traits.length > 0 && <p>Traits of the elites: {chamber.traits.join('; ')}</p>}
          </>}
          {chamber.doors.length > 0 && <>
            <h4>Doors</h4>
            <ul>{chamber.doors.map((door, index) => <li key={index} className={door.taken ? 'taken' : ''}>{KINDS[door.kind] ?? door.kind} for {REWARDS[door.reward] ?? door.reward}{door.twist && `, ${TWISTS.find(({ value }) => value === door.twist)?.label ?? door.twist}`}{door.taken && ' (taken here)'}</li>)}</ul>
          </>}
        </div>
      </div>}
    </div>
  );
}

const total = (chamber: ExampleChamber) => Object.values(chamber.enemies).reduce((sum, amount) => sum + amount, 0);

function ChamberMap({ rows }: { rows: string[] }) {
  const canvas = useRef<HTMLCanvasElement>(null);
  useEffect(() => {
    const context = canvas.current?.getContext('2d');
    if (!context) return;
    const size = Math.floor(512 / Math.max(rows.length, rows[0]?.length ?? 1));
    canvas.current!.width = (rows[0]?.length ?? 1) * size;
    canvas.current!.height = rows.length * size;
    rows.forEach((row, z) => [...row].forEach((sign, x) => {
      if (sign === ' ') return;
      context.fillStyle = COLORS[sign] ?? COLORS['.'];
      context.fillRect(x * size, z * size, size, size);
    }));
  }, [rows]);
  return <canvas ref={canvas} role="img" aria-label="The chamber from above" />;
}
