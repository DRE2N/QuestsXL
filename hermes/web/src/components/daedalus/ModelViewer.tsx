import { useEffect, useRef, useState } from 'react';
import { Box, Center, Loader, Text } from '@mantine/core';
import { apiRaw } from '../../api/client';
import { readModel, type Model } from './bbmodel';
import { ModelRenderer, type Camera } from './modelRenderer';

const START: Camera = { turn: 150, tilt: 20, zoom: 1 };
/** Animations that play once start again after this many ticks. */
const PAUSE = 20;

/** A model to look at from all sides.
 *  @param version changes when the file does
 *  @param animation the name of what it plays, or nothing to stand still
 *  @param onLoaded gets the animations of the file */
export function ModelViewer({ path, version, animation, onLoaded }: { path: string; version?: string; animation?: string; onLoaded: (animations: string[]) => void }) {
  const canvas = useRef<HTMLCanvasElement | null>(null);
  const camera = useRef(START);
  const redraw = useRef(() => {});
  const [shown, setShown] = useState<{ model: Model; renderer: ModelRenderer }>();
  const [error, setError] = useState('');

  useEffect(() => {
    let renderer: ModelRenderer | undefined, closed = false;
    setShown(undefined);
    setError('');
    camera.current = START;
    void (async () => {
      try {
        const response = await apiRaw(`/api/files/daedalusModels/download?path=${encodeURIComponent(path)}`);
        const model = readModel(await response.json());
        if (closed || !canvas.current) return;
        renderer = await ModelRenderer.create(canvas.current, model);
        if (closed) return renderer.dispose();
        setShown({ model, renderer });
        onLoaded(model.animations.map(({ name }) => name));
      } catch (failure) {
        if (!closed) setError(failure instanceof Error ? failure.message : String(failure));
      }
    })();
    return () => { closed = true; renderer?.dispose(); };
  }, [path, version]);

  useEffect(() => {
    const element = canvas.current;
    if (!shown || !element) return;
    const playing = shown.model.animations.find(({ name, duration }) => name === animation && duration > 0);
    const start = performance.now();
    let frame = 0;
    const draw = () => {
      cancelAnimationFrame(frame);
      const passed = (performance.now() - start) / 50;
      const time = !playing ? 0 : playing.loops ? passed % playing.duration : Math.min(passed % (playing.duration + PAUSE), playing.duration);
      shown.renderer.draw(camera.current, playing, time);
      if (playing) frame = requestAnimationFrame(draw);
    };
    redraw.current = draw;
    // React listens passively, which would scroll the page along.
    const wheel = (event: WheelEvent) => {
      event.preventDefault();
      camera.current = { ...camera.current, zoom: Math.min(Math.max(camera.current.zoom * Math.exp(-event.deltaY * 0.0015), 0.3), 8) };
      draw();
    };
    element.addEventListener('wheel', wheel, { passive: false });
    const size = new ResizeObserver(draw);
    size.observe(element);
    draw();
    return () => {
      cancelAnimationFrame(frame);
      redraw.current = () => {};
      element.removeEventListener('wheel', wheel);
      size.disconnect();
    };
  }, [shown, animation]);

  return <Box pos="relative" h={380}>
    <canvas key={`${path}/${version}`} ref={canvas} role="img" aria-label="3D preview of the model" style={{ width: '100%', height: '100%', display: 'block', cursor: 'grab', touchAction: 'none' }}
      onPointerDown={(event) => event.currentTarget.setPointerCapture(event.pointerId)}
      onPointerMove={(event) => {
        if (!event.currentTarget.hasPointerCapture(event.pointerId)) return;
        const { turn, tilt, zoom } = camera.current;
        camera.current = { turn: turn + event.movementX * 0.5, tilt: Math.min(Math.max(tilt + event.movementY * 0.5, -90), 90), zoom };
        redraw.current();
      }}
      onDoubleClick={() => { camera.current = START; redraw.current(); }} />
    {!shown && <Center pos="absolute" inset={0}>{error ? <Text size="sm" c="red">{error}</Text> : <Loader size="sm" />}</Center>}
    {shown && <Text size="xs" c="dimmed" pos="absolute" left={0} bottom={0} style={{ pointerEvents: 'none' }}>{sizeOf(shown.model)} · Drag to turn, scroll to zoom</Text>}
  </Box>;
}

function sizeOf({ min, max }: Model) {
  const [width, height, depth] = [0, 1, 2].map((axis) => ((max[axis] - min[axis]) / 16).toFixed(1));
  return `${width} × ${depth} blocks, ${height} high`;
}
