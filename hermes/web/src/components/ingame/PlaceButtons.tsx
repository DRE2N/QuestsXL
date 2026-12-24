import { ActionIcon, Button, Group, Tooltip } from '@mantine/core';
import { IconEye, IconFocus2, IconPointer, IconRun } from '@tabler/icons-react';
import type { Point } from '../../model/places';
import { JOIN_FIRST, useInGame, type InGamePlace } from './InGame';

/** Fills a location from the game and shows it there. */
export function PlaceButtons({ label, point, block, disabled, onChange }: {
  label: string; point: Point | null;
  /** The location is a block itself and not a spot to stand on. */
  block?: boolean;
  disabled: boolean; onChange: (place: InGamePlace) => void;
}) {
  const game = useInGame();
  const offline = !game.online;
  const pick = async () => {
    const place = await game.pick();
    if (place) onChange(block ? place : { ...place, y: place.y + 1 });
  };
  const stand = async () => {
    const place = await game.position();
    if (place) onChange(place);
  };
  return (
    <Tooltip label={JOIN_FIRST} disabled={!offline}>
      <Group gap={6} wrap="nowrap">
        <Button size="compact-sm" variant="light" leftSection={<IconFocus2 size={15} />} disabled={disabled || offline} onClick={() => void stand()}>My position</Button>
        <Button size="compact-sm" variant="light" leftSection={<IconPointer size={15} />} disabled={disabled || offline} onClick={() => void pick()}>Pick in game</Button>
        <span style={{ flex: 1 }} />
        {game.canTeleport && <Tooltip label="Teleport me there" disabled={offline}><ActionIcon variant="subtle" aria-label="Teleport me there" disabled={offline || !point} onClick={() => point && void game.teleport(point)}><IconRun size={17} /></ActionIcon></Tooltip>}
        <Tooltip label="Mark it in game" disabled={offline}><ActionIcon variant="subtle" aria-label="Mark it in game" disabled={offline || !point} onClick={() => point && void game.show([{ ...point, label }])}><IconEye size={17} /></ActionIcon></Tooltip>
      </Group>
    </Tooltip>
  );
}
