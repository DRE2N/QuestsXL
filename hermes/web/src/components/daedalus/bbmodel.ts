/**
 * Reads .bbmodel files for the preview and poses them the way Daedalus does in the game. Lengths are in Blockbench
 * units, so a block is 16.
 */
export type Vector = [number, number, number];
/** Column by column, as WebGL wants it. */
export type Matrix = Float32Array;

type Channel = 'rotation' | 'position' | 'scale';
type Keyframe = { time: number; interpolation: string; value: Vector };
type Bone = { name: string; parent: number; origin: Vector; rotation: Vector; /** Outside of all bones, which animated models leave out. */ loose: boolean };
export type ModelAnimation = { name: string; /** In ticks. */ duration: number; loops: boolean; bones: Map<number, Partial<Record<Channel, Keyframe[]>>> };
/** Triangles of one bone with one texture: position, normal, texture position and whether it glows, 9 numbers for each corner. */
export type Mesh = { bone: number; texture: number; vertices: Float32Array };
export type Model = { bones: Bone[]; meshes: Mesh[]; textures: { source: string }[]; animations: ModelAnimation[]; min: Vector; max: Vector };

type Json = Record<string, any>;

const VERTEX_SIZE = 9;

export function readModel(json: Json): Model {
  const newFormat = Number.parseInt(json.meta?.format_version ?? '0', 10) >= 5;
  const groups = new Map<string, Json>((json.groups ?? []).map((group: Json) => [group.uuid, group]));
  const elements = new Map<string, Json>((json.elements ?? []).map((element: Json) => [element.uuid, element]));
  const textures: Json[] = json.textures ?? [];
  const bones: Bone[] = [];
  const cubes = new Map<number, Json[]>();

  const visit = (node: Json, parent: number) => {
    const group = { ...node, ...groups.get(node.uuid) };
    const name = String(group.name ?? '');
    if (parent < 0 && name.toLowerCase() === 'hitbox') return;
    const index = bones.push({ name, parent, origin: vector(group.origin), rotation: vector(group.rotation), loose: false }) - 1;
    const hidden = name.startsWith('b_') || name.toLowerCase() === 'hitbox';
    for (const child of node.children ?? []) {
      if (typeof child !== 'string') visit(child, index);
      else if (!hidden && elements.has(child)) cubes.set(index, [...cubes.get(index) ?? [], elements.get(child)!]);
    }
  };
  const loose: Json[] = [];
  for (const node of json.outliner ?? []) {
    if (typeof node !== 'string') visit(node, -1);
    else if (elements.has(node)) loose.push(elements.get(node)!);
  }
  if (loose.length > 0) cubes.set(bones.push({ name: '', parent: -1, origin: [0, 0, 0], rotation: [0, 0, 0], loose: true }) - 1, loose);

  const meshes: Mesh[] = [];
  for (const [bone, own] of cubes) {
    const byTexture = new Map<number, number[]>();
    for (const cube of own) addCube(cube, textures, byTexture);
    for (const [texture, vertices] of byTexture) meshes.push({ bone, texture, vertices: new Float32Array(vertices) });
  }

  const model: Model = { bones, meshes, textures: textures.map(({ source }) => ({ source })), animations: [], min: [0, 0, 0], max: [0, 0, 0] };
  const byName = new Map(bones.map((bone, index) => [bone.name, index]));
  model.animations = (json.animations ?? []).map((animation: Json) => readAnimation(animation, byName, newFormat));
  measure(model);
  return model;
}

function readAnimation(animation: Json, byName: Map<string, number>, newFormat: boolean): ModelAnimation {
  const bones: ModelAnimation['bones'] = new Map();
  for (const animator of Object.values<Json>(animation.animators ?? {})) {
    const bone = byName.get(animator.name);
    if (bone === undefined) continue;
    const channels: Partial<Record<Channel, Keyframe[]>> = {};
    for (const keyframe of animator.keyframes ?? []) {
      const channel = keyframe.channel as Channel;
      if (!['rotation', 'position', 'scale'].includes(channel)) continue;
      const point = keyframe.data_points?.[0] ?? {};
      const value = [point.x, point.y, point.z].map((part) => amount(part, channel)) as Vector;
      // Until version 5, Blockbench counted these the other way around.
      if (!newFormat && channel !== 'scale') value[0] = -value[0];
      if (!newFormat && channel === 'rotation') value[1] = -value[1];
      (channels[channel] ??= []).push({ time: Math.round(keyframe.time * 20), interpolation: keyframe.interpolation, value });
    }
    for (const keyframes of Object.values(channels)) keyframes.sort((left, right) => left.time - right.time);
    bones.set(bone, channels);
  }
  return { name: animation.name, duration: Math.round((animation.length ?? 0) * 20), loops: animation.loop === 'loop', bones };
}

function amount(value: unknown, channel: Channel) {
  if (value === undefined || String(value).trim() === '') return channel === 'scale' ? 1 : 0;
  // Formulas do not work in the game either.
  return Number.isFinite(Number(value)) ? Number(value) : 0;
}

/** Between keyframes, as Daedalus reads it. */
function sample(keyframes: Keyframe[] | undefined, time: number): Vector | null {
  if (!keyframes?.length) return null;
  let next = 0;
  while (next < keyframes.length && keyframes[next].time <= time) next++;
  if (next === 0) return keyframes[0].value;
  if (next === keyframes.length) return keyframes[next - 1].value;
  const from = keyframes[next - 1], to = keyframes[next];
  if (from.interpolation === 'step') return from.value;
  const t = (time - from.time) / (to.time - from.time);
  if (from.interpolation === 'catmullrom' || to.interpolation === 'catmullrom') {
    const before = keyframes[next - 2] ?? from, after = keyframes[next + 1] ?? to;
    return from.value.map((a, axis) => {
      const b = to.value[axis], start = (b - before.value[axis]) / 2, end = (after.value[axis] - a) / 2;
      return (2 * a - 2 * b + start + end) * t ** 3 + (-3 * a + 3 * b - 2 * start - end) * t ** 2 + start * t + a;
    }) as Vector;
  }
  const eased = to.interpolation === 'bezier' ? t * t * (3 - 2 * t) : t;
  return from.value.map((a, axis) => a + (to.value[axis] - a) * eased) as Vector;
}

/** Where every bone is at a time in ticks, or in the pose of the file without an animation. */
export function pose(model: Model, animation?: ModelAnimation, time = 0): Matrix[] {
  const result: Matrix[] = [];
  // Parents always come before their children.
  for (const [index, bone] of model.bones.entries()) {
    const channels = animation?.bones.get(index);
    const moved = sample(channels?.position, time), turned = sample(channels?.rotation, time), scaled = sample(channels?.scale, time);
    const own = translation(bone.origin.map((value, axis) => value + (moved?.[axis] ?? 0)) as Vector);
    if (turned) rotate(own, turned);
    rotate(own, bone.rotation);
    if (scaled) for (let cell = 0; cell < 12; cell++) own[cell] *= scaled[0];
    const local = multiply(own, translation(bone.origin.map((value) => -value) as Vector));
    result.push(bone.parent < 0 ? local : multiply(result[bone.parent], local));
  }
  return result;
}

/** Corners as seen from outside, from the top left and clockwise. Each picks an end of the cube for x, y and z. */
const FACES: Record<string, { normal: Vector; corners: Vector[] }> = {
  north: { normal: [0, 0, -1], corners: [[1, 1, 0], [0, 1, 0], [0, 0, 0], [1, 0, 0]] },
  south: { normal: [0, 0, 1], corners: [[0, 1, 1], [1, 1, 1], [1, 0, 1], [0, 0, 1]] },
  east: { normal: [1, 0, 0], corners: [[1, 1, 1], [1, 1, 0], [1, 0, 0], [1, 0, 1]] },
  west: { normal: [-1, 0, 0], corners: [[0, 1, 0], [0, 1, 1], [0, 0, 1], [0, 0, 0]] },
  up: { normal: [0, 1, 0], corners: [[0, 1, 0], [1, 1, 0], [1, 1, 1], [0, 1, 1]] },
  down: { normal: [0, -1, 0], corners: [[0, 0, 1], [1, 0, 1], [1, 0, 0], [0, 0, 0]] }
};

function addCube(cube: Json, textures: Json[], byTexture: Map<number, number[]>) {
  if (cube.type && cube.type !== 'cube' || !cube.faces || !cube.from || !cube.to) return;
  const origin = vector(cube.origin);
  const place = translation(origin);
  rotate(place, vector(cube.rotation));
  const matrix = multiply(place, translation(origin.map((value) => -value) as Vector));
  const ends = [vector(cube.from), vector(cube.to)];
  for (const [side, { normal, corners }] of Object.entries(FACES)) {
    const face = cube.faces[side];
    if (!face || typeof face.texture !== 'number' || !textures[face.texture]) continue;
    const texture = textures[face.texture];
    const width = texture.uv_width || texture.width || 16, height = texture.uv_height || texture.height || 16;
    // Animated textures have their pictures below each other, and the preview shows the first.
    const pictures = texture.height > texture.width && texture.uv_height && texture.height !== texture.uv_height ? Math.floor(texture.height / texture.width) : 1;
    const [left, top, right, bottom] = face.uv;
    const uv = [[left, top], [right, top], [right, bottom], [left, bottom]];
    const turns = Math.round((face.rotation ?? 0) / 90);
    const points = corners.map((corner, index) => {
      const [u, v] = uv[(index - turns + 8) % 4];
      return [...transform(matrix, corner.map((end, axis) => ends[end][axis]) as Vector), ...transform(matrix, normal, 0), u / width, v / height / pictures, cube.light_emission > 0 ? 1 : 0];
    });
    let target = byTexture.get(face.texture);
    if (!target) byTexture.set(face.texture, target = []);
    for (const corner of [0, 3, 2, 0, 2, 1]) target.push(...points[corner]);
  }
}

function measure(model: Model) {
  const matrices = pose(model);
  const min: Vector = [Infinity, Infinity, Infinity], max: Vector = [-Infinity, -Infinity, -Infinity];
  for (const { bone, vertices } of model.meshes) for (let at = 0; at < vertices.length; at += VERTEX_SIZE) {
    transform(matrices[bone], [vertices[at], vertices[at + 1], vertices[at + 2]]).forEach((value, axis) => {
      min[axis] = Math.min(min[axis], value);
      max[axis] = Math.max(max[axis], value);
    });
  }
  if (model.meshes.length > 0) Object.assign(model, { min, max });
}

const vector = (value: unknown): Vector => Array.isArray(value) ? [Number(value[0]) || 0, Number(value[1]) || 0, Number(value[2]) || 0] : [0, 0, 0];

export const translation = ([x, y, z]: Vector): Matrix => new Float32Array([1, 0, 0, 0, 0, 1, 0, 0, 0, 0, 1, 0, x, y, z, 1]);

export function multiply(left: Matrix, right: Matrix): Matrix {
  const result = new Float32Array(16);
  for (let column = 0; column < 4; column++) for (let row = 0; row < 4; row++) {
    for (let cell = 0; cell < 4; cell++) result[column * 4 + row] += left[cell * 4 + row] * right[column * 4 + cell];
  }
  return result;
}

/** Turns around z, then y, then x, in degrees. */
export function rotate(matrix: Matrix, degrees: Vector) {
  for (const axis of [2, 1, 0]) {
    if (degrees[axis] === 0) continue;
    const angle = degrees[axis] * Math.PI / 180, sin = Math.sin(angle), cos = Math.cos(angle);
    const first = (axis + 1) % 3 * 4, second = (axis + 2) % 3 * 4;
    for (let row = 0; row < 4; row++) {
      const a = matrix[first + row], b = matrix[second + row];
      matrix[first + row] = a * cos + b * sin;
      matrix[second + row] = b * cos - a * sin;
    }
  }
}

function transform(matrix: Matrix, [x, y, z]: Vector, w = 1): Vector {
  return [0, 1, 2].map((row) => matrix[row] * x + matrix[4 + row] * y + matrix[8 + row] * z + matrix[12 + row] * w) as Vector;
}
