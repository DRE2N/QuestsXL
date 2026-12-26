import { useEffect, useMemo, useState } from 'react';
import { Badge, Button, CloseButton, Group, Loader, Modal, SegmentedControl, Stack, Text, Title } from '@mantine/core';
import { IconArrowLeft, IconReplace, IconShield } from '@tabler/icons-react';
import { api } from '../../api/client';
import { timeAgo } from '../../model/editBuffers';
import { byFile, completeResult, notesOf, sameZones, signed, STATES, type Box, type MapUpdate, type UpdateResult, type Zone } from '../../model/mapUpdates';
import { boxBetween, MapStage } from './MapStage';

const LEGEND = [['#3c82eb', 'From the new map'], ['#f0a528', 'Built here, stays'], ['#28c8a0', 'Built here, moves with the ground'], ['#a050dc', 'New map left out next to a build'], ['#e61e3c', 'Changed on both sides, world stays'], ['#5a4632', 'Too different, stays']];
type Picture = 'after' | 'before' | 'changes';
type Confirm = 'schedule' | 'undo' | 'delete';

export function UpdatePreview({ update, isEditor, isAdmin, onBack, onChanged, onOpenServer, onError }: {
  update: MapUpdate; isEditor: boolean; isAdmin: boolean; onBack: () => void; onChanged: () => Promise<void>; onOpenServer: () => void; onError: (message: string) => void;
}) {
  const [result, setResult] = useState<UpdateResult>();
  const [picture, setPicture] = useState<Picture>('after');
  const [zones, setZones] = useState<Zone[]>(update.zones);
  const [drawing, setDrawing] = useState<'keep' | 'take'>();
  const [target, setTarget] = useState<Box>();
  const [run, setRun] = useState(0);
  const [busy, setBusy] = useState(false);
  const [confirm, setConfirm] = useState<Confirm>();
  const hasPreview = update.state !== 'RUNNING' && update.state !== 'FAILED';
  const editable = isEditor && update.state === 'READY';

  useEffect(() => {
    if (!hasPreview) { setResult(undefined); return; }
    let cancelled = false;
    api<Partial<UpdateResult>>(`/api/map-updates/result?id=${update.id}`).then((next) => { if (!cancelled) { setResult(completeResult(next)); setRun(Date.now()); } }).catch((error) => onError(error.message));
    return () => { cancelled = true; };
  }, [update.id, hasPreview]);

  const bounds = useMemo<Box | undefined>(() => result?.bounds && { x: result.bounds[0], z: result.bounds[1], width: result.bounds[2], depth: result.bounds[3] }, [result]);
  const files = useMemo(() => byFile(result?.positions ?? []), [result]);
  const pieces = result?.pieces.filter((piece) => piece.check) ?? [];
  const changed = !sameZones(zones, update.zones);

  const act = async (path: string, body: object = {}) => {
    setBusy(true);
    try {
      await api(`/api/map-updates/${path}`, { method: 'POST', body: JSON.stringify({ id: update.id, ...body }) });
      setConfirm(undefined);
      if (path === 'delete') onBack();
      await onChanged();
    } catch (error) {
      setConfirm(undefined);
      onError(error instanceof Error ? error.message : String(error));
    } finally {
      setBusy(false);
    }
  };
  const show = (x: number, z: number, radius = 24) => setTarget({ x: x - radius, z: z - radius, width: radius * 2, depth: radius * 2 });

  return (
    <div className="mapUpdateLayout">
      {result && bounds
        ? <MapStage focus={target ?? bounds} drawing={drawing} onArea={(from, to) => {
            const { x, z, width, depth } = boxBetween(from, to);
            setZones([...zones, { keep: drawing === 'keep', x1: x, z1: z, x2: x + width - 1, z2: z + depth - 1 }]);
            setDrawing(undefined);
          }} overlay={<>
            <div className="mapOverlay mapPictures"><SegmentedControl size="xs" aria-label="Picture" value={picture} onChange={(value) => setPicture(value as Picture)} data={[{ value: 'before', label: 'Before' }, { value: 'after', label: 'After' }, { value: 'changes', label: 'Changes' }]} /></div>
            {drawing && <div className="mapOverlay mapDetail"><div><b>Drag over the area</b><span>{drawing === 'keep' ? 'It stays as it is now.' : 'It becomes like the new map, builds are lost.'}</span></div><Button size="compact-sm" variant="light" onClick={() => setDrawing(undefined)}>Cancel</Button></div>}
            {!drawing && picture === 'changes' && <ul className="mapOverlay mapLegend">{LEGEND.map(([color, label]) => <li key={label}><i style={{ background: color }} />{label}</li>)}</ul>}
          </>}>
            {(place) => <>
              {/* All three stay loaded, so that switching shows the difference at once */}
              {(['before', 'after', 'changes'] as const).map((name) => <img key={name} className="mapPicture" alt="" draggable={false} src={`/api/map-updates/picture?id=${update.id}&name=${name}&v=${run}`} style={{ ...place(bounds), opacity: 1, visibility: name === picture ? 'visible' : 'hidden' }} />)}
              {pieces.map((piece) => <span key={piece.box.join()} className="mapZone check" style={place({ x: piece.box[0], z: piece.box[1], width: piece.box[2] - piece.box[0] + 1, depth: piece.box[3] - piece.box[1] + 1 })} />)}
              {zones.map((zone, index) => <span key={index} className={`mapZone ${zone.keep ? 'keep' : 'take'}`} style={place({ x: zone.x1, z: zone.z1, width: zone.x2 - zone.x1 + 1, depth: zone.z2 - zone.z1 + 1 })} />)}
              {result.positions.filter((position) => position.check).map((position, index) => <span key={index} className="mapSpot" style={{ ...place({ x: position.x, z: position.z, width: 0, depth: 0 }), width: 10, height: 10 }} />)}
            </>}
          </MapStage>
        : <div className="mapUpdateWaiting" role="status">
            {update.state === 'FAILED' ? <><b>The preview could not be created</b><pre>{update.message}</pre></>
              : result ? <><b>Only the area outside of the regions changes</b><span>It gets the new map as it is.</span></>
              : <><Loader size="sm" /><b>{update.message || 'Loading'}</b>{update.state === 'RUNNING' && <span>You can leave this page, the preview goes on.</span>}</>}
          </div>}

      <aside className="mapUpdatePanel">
        <div className="mapUpdateScroll">
          <Button variant="subtle" size="compact-sm" leftSection={<IconArrowLeft size={15} />} onClick={onBack} ml={-8} mb="xs">All updates</Button>
          <Title order={2}>{update.names.join(', ')}</Title>
          <Badge color={STATES[update.state].color} mt={8}>{STATES[update.state].label}</Badge>
          <Text size="sm" c="dimmed" mt={8}>{update.oldMap} → {update.newMap}<br />{update.author}, {timeAgo(update.createdAt)}</Text>
          {update.message && update.state !== 'RUNNING' && update.state !== 'FAILED' && <Text size="sm" mt="sm" className="mapNoteText">{update.message}</Text>}

          {result && <Stack gap="xl" mt="xl">
            <section>
              <Title order={3} mb={6}>Result</Title>
              <dl className="statList">
                {bounds && <><dt>From the new map</dt><dd>{result.applied.toLocaleString('en')} blocks</dd>
                <dt>Built here, stays</dt><dd>{result.kept.toLocaleString('en')} blocks</dd></>}
                {result.outsideChunks > 0 && <><dt>Outside of the regions</dt><dd>{result.outsideChunks.toLocaleString('en')} chunks replaced</dd></>}
                {(result.lowestMove !== 0 || result.highestMove !== 0) && <><dt>Ground</dt><dd>{[result.lowestMove < 0 && `down ${-result.lowestMove}`, result.highestMove > 0 && `up ${result.highestMove}`].filter(Boolean).join(', ')} at most</dd></>}
              </dl>
              {notesOf(result).map((note) => <Text key={note} size="sm" mt="sm" className="mapNoteText">{note}</Text>)}
            </section>
            {pieces.length > 0 && <section>
              <Title order={3} mb={2}>Builds to check</Title>
              <Text size="sm" c="dimmed" mb={6}>The ground below changes unevenly here.</Text>
              {pieces.slice(0, 30).map((piece) => { const x = (piece.box[0] + piece.box[2]) >> 1, z = (piece.box[1] + piece.box[3]) >> 1;
                return <button key={piece.box.join()} type="button" className="categoryLink" onClick={() => show(x, z, Math.max(24, piece.box[2] - piece.box[0], piece.box[3] - piece.box[1]))}>{x}, {z}<small>{piece.by === 0 ? 'stays' : signed(piece.by)}</small></button>; })}
              {pieces.length > 30 && <Text size="sm" c="dimmed">and {pieces.length - 30} smaller ones</Text>}
            </section>}
            {files.length > 0 && <section>
              <Title order={3} mb={2}>Content that moves</Title>
              <Text size="sm" c="dimmed" mb={6}>Spawners, quests and other positions follow the ground.</Text>
              {files.map(({ file, name, folder, entries, check }) => <button key={file} type="button" className="categoryLink" title={folder} onClick={() => { const entry = entries.find((position) => position.check) ?? entries[0]; show(entry.x, entry.z); }}>
                {name}<small>{check ? 'please check' : [...new Set(entries.map((entry) => signed(entry.by)))].slice(0, 2).join(', ')}</small>
              </button>)}
            </section>}
            {bounds && (editable || zones.length > 0) && <section>
              <Title order={3} mb={6}>Areas</Title>
              {zones.map((zone, index) => <Group key={index} gap={4} wrap="nowrap">
                <button type="button" className="categoryLink" onClick={() => show((zone.x1 + zone.x2) / 2, (zone.z1 + zone.z2) / 2, Math.max(24, zone.x2 - zone.x1, zone.z2 - zone.z1))}>
                  {zone.keep ? 'Protected' : 'Taken from the new map'}<small>{zone.x2 - zone.x1 + 1} × {zone.z2 - zone.z1 + 1}</small></button>
                {editable && <CloseButton size="sm" aria-label="Remove area" onClick={() => setZones(zones.filter((_, other) => other !== index))} />}
              </Group>)}
              {editable && <Group gap="xs" mt="xs">
                <Button size="compact-sm" variant="light" leftSection={<IconShield size={15} />} onClick={() => setDrawing('keep')}>Protect area</Button>
                <Button size="compact-sm" variant="light" leftSection={<IconReplace size={15} />} onClick={() => setDrawing('take')}>Take new map</Button>
              </Group>}
            </section>}
          </Stack>}
        </div>

        <footer>
          {update.state === 'READY' && (changed
            ? <Button fullWidth loading={busy} onClick={() => void act('start', { zones })}>Update preview</Button>
            : isAdmin ? <Button fullWidth disabled={!result} onClick={() => setConfirm('schedule')}>Apply at the next restart</Button>
              : <Text size="sm" c="dimmed">An admin can apply this update.</Text>)}
          {update.state === 'FAILED' && isEditor && <Button fullWidth loading={busy} onClick={() => void act('start', { zones: update.zones })}>Try again</Button>}
          {update.state === 'SCHEDULED' && isAdmin && <><Button fullWidth variant="light" onClick={onOpenServer}>Open server control</Button><Button fullWidth variant="subtle" mt={6} loading={busy} onClick={() => void act('unschedule')}>Don't apply</Button></>}
          {update.state === 'APPLIED' && isAdmin && <Button fullWidth variant="light" onClick={() => setConfirm('undo')}>Undo at the next restart</Button>}
          {update.state === 'UNDO_SCHEDULED' && isAdmin && <Button fullWidth variant="light" loading={busy} onClick={() => void act('keep')}>Don't undo</Button>}
          {isEditor && ['RUNNING', 'READY', 'FAILED', 'UNDONE'].includes(update.state) && <Button fullWidth variant="subtle" mt={6} onClick={() => setConfirm('delete')}>{update.state === 'RUNNING' ? 'Cancel preview' : 'Delete'}</Button>}
        </footer>
      </aside>

      <Modal opened={Boolean(confirm)} onClose={() => setConfirm(undefined)} title={confirm === 'schedule' ? 'Apply this update?' : confirm === 'undo' ? 'Undo this update?' : 'Delete this preview?'}>
        <Text size="sm">{confirm === 'schedule' ? `The next restart changes the world in ${update.names.join(', ')} and takes a few minutes longer. ${result?.outsideChunks ? 'Things built in the regions until then are kept, everything outside of them is replaced where the map changed.' : 'Things built until then are kept.'} You can undo the update later.`
          : confirm === 'undo' ? 'The next restart brings back the chunks that this update changed, as they were before it. Everything built in them since is lost.'
          : 'The world does not change.'}</Text>
        <Group justify="flex-end" mt="lg">
          <Button variant="subtle" onClick={() => setConfirm(undefined)}>Cancel</Button>
          <Button loading={busy} color={confirm === 'schedule' ? undefined : 'red'} onClick={() => void act(confirm!)}>{confirm === 'schedule' ? 'Apply at the next restart' : confirm === 'undo' ? 'Undo at the next restart' : 'Delete'}</Button>
        </Group>
      </Modal>
    </div>
  );
}
