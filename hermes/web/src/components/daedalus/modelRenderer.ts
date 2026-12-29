import { multiply, pose, rotate, translation, type Matrix, type Model, type ModelAnimation } from './bbmodel';

/** @param turn around the model, in degrees
 *  @param tilt from above, in degrees
 *  @param zoom 1 shows all of it */
export type Camera = { turn: number; tilt: number; zoom: number };

const VERTEX = `
attribute vec3 position; attribute vec3 normal; attribute vec2 uv; attribute float glow;
uniform mat4 view; uniform mat4 bone;
varying vec2 at; varying float light;
void main() {
  gl_Position = view * bone * vec4(position, 1.0);
  vec3 side = mat3(bone) * normal;
  side = dot(side, side) > 0.0 ? normalize(side) : vec3(0.0, 1.0, 0.0);
  vec3 part = side * side;
  // Sides are as bright as those of blocks.
  light = glow > 0.5 ? 1.0 : part.x * 0.6 + part.z * 0.8 + part.y * (side.y > 0.0 ? 1.0 : 0.5);
  at = uv;
}`;
const FRAGMENT = `
precision mediump float;
uniform sampler2D picture; uniform vec4 color; uniform bool plain; uniform bool translucent;
varying vec2 at; varying float light;
void main() {
  if (plain) { gl_FragColor = vec4(color.rgb * color.a, color.a); return; }
  vec4 texel = texture2D(picture, at);
  if (texel.a < 0.1 || (texel.a < 0.95) != translucent) discard;
  gl_FragColor = vec4(texel.rgb * light * texel.a, texel.a);
}`;
const STRIDE = 36;

/** Draws one model into a canvas. */
export class ModelRenderer {
  private readonly gl: WebGLRenderingContext;
  private readonly program: WebGLProgram;
  private readonly meshes: { bone: number; texture: WebGLTexture | null; buffer: WebGLBuffer; corners: number }[];
  private readonly grid: { buffer: WebGLBuffer; corners: number };

  static async create(canvas: HTMLCanvasElement, model: Model) {
    const pictures = await Promise.all(model.textures.map(({ source }) => load(source)));
    return new ModelRenderer(canvas, model, pictures);
  }

  private constructor(private readonly canvas: HTMLCanvasElement, private readonly model: Model, pictures: (HTMLImageElement | null)[]) {
    const gl = canvas.getContext('webgl');
    if (!gl) throw new Error('This browser cannot show 3D models.');
    this.gl = gl;
    this.program = gl.createProgram()!;
    for (const [type, source] of [[gl.VERTEX_SHADER, VERTEX], [gl.FRAGMENT_SHADER, FRAGMENT]] as const) {
      const shader = gl.createShader(type)!;
      gl.shaderSource(shader, source);
      gl.compileShader(shader);
      gl.attachShader(this.program, shader);
    }
    ['position', 'normal', 'uv', 'glow'].forEach((name, index) => gl.bindAttribLocation(this.program, index, name));
    gl.linkProgram(this.program);
    if (!gl.getProgramParameter(this.program, gl.LINK_STATUS)) throw new Error('This browser cannot show 3D models.');
    const textures = pictures.map((picture) => picture && this.texture(picture));
    this.meshes = model.meshes.map(({ bone, texture, vertices }) => ({ bone, texture: textures[texture], buffer: this.buffer(vertices), corners: vertices.length * 4 / STRIDE }));
    const lines = gridLines(model);
    this.grid = { buffer: this.buffer(lines), corners: lines.length * 4 / STRIDE };
  }

  private texture(picture: HTMLImageElement) {
    const { gl } = this;
    const texture = gl.createTexture()!;
    gl.bindTexture(gl.TEXTURE_2D, texture);
    gl.texImage2D(gl.TEXTURE_2D, 0, gl.RGBA, gl.RGBA, gl.UNSIGNED_BYTE, picture);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MIN_FILTER, gl.NEAREST);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_MAG_FILTER, gl.NEAREST);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_S, gl.CLAMP_TO_EDGE);
    gl.texParameteri(gl.TEXTURE_2D, gl.TEXTURE_WRAP_T, gl.CLAMP_TO_EDGE);
    return texture;
  }

  private buffer(vertices: Float32Array) {
    const buffer = this.gl.createBuffer()!;
    this.gl.bindBuffer(this.gl.ARRAY_BUFFER, buffer);
    this.gl.bufferData(this.gl.ARRAY_BUFFER, vertices, this.gl.STATIC_DRAW);
    return buffer;
  }

  /** @param time in ticks since the animation started */
  draw(camera: Camera, animation?: ModelAnimation, time = 0) {
    const { gl, canvas, program } = this;
    const ratio = Math.min(devicePixelRatio, 2);
    const width = Math.round(canvas.clientWidth * ratio), height = Math.round(canvas.clientHeight * ratio);
    if (width === 0 || height === 0) return;
    if (canvas.width !== width || canvas.height !== height) Object.assign(canvas, { width, height });
    gl.viewport(0, 0, width, height);
    gl.clearColor(0, 0, 0, 0);
    gl.clear(gl.COLOR_BUFFER_BIT | gl.DEPTH_BUFFER_BIT);
    gl.enable(gl.DEPTH_TEST);
    gl.enable(gl.BLEND);
    gl.blendFunc(gl.ONE, gl.ONE_MINUS_SRC_ALPHA);
    gl.useProgram(program);
    for (let index = 0; index < 4; index++) gl.enableVertexAttribArray(index);
    const uniform = (name: string) => gl.getUniformLocation(program, name);
    gl.uniformMatrix4fv(uniform('view'), false, this.view(camera, width / height));

    const bone = uniform('bone');
    gl.uniform1i(uniform('plain'), 1);
    gl.uniform4f(uniform('color'), 0.5, 0.5, 0.5, 0.45);
    gl.uniformMatrix4fv(bone, false, translation([0, 0, 0]));
    this.bind(this.grid.buffer);
    gl.drawArrays(gl.LINES, 0, this.grid.corners);

    gl.uniform1i(uniform('plain'), 0);
    gl.enable(gl.CULL_FACE);
    const matrices = pose(this.model, animation, time);
    for (const translucent of [false, true]) {
      gl.uniform1i(uniform('translucent'), Number(translucent));
      gl.depthMask(!translucent);
      for (const mesh of this.meshes) {
        if (!mesh.texture || animation && this.model.bones[mesh.bone].loose) continue;
        gl.uniformMatrix4fv(bone, false, matrices[mesh.bone]);
        gl.bindTexture(gl.TEXTURE_2D, mesh.texture);
        this.bind(mesh.buffer);
        gl.drawArrays(gl.TRIANGLES, 0, mesh.corners);
      }
    }
    gl.depthMask(true);
    gl.disable(gl.CULL_FACE);
  }

  private bind(buffer: WebGLBuffer) {
    const { gl } = this;
    gl.bindBuffer(gl.ARRAY_BUFFER, buffer);
    [[3, 0], [3, 12], [2, 24], [1, 32]].forEach(([size, offset], index) => gl.vertexAttribPointer(index, size, gl.FLOAT, false, STRIDE, offset));
  }

  private view({ turn, tilt, zoom }: Camera, aspect: number): Matrix {
    const { min, max } = this.model;
    const radius = Math.max(Math.hypot(max[0] - min[0], max[1] - min[1], max[2] - min[2]) / 2, 4);
    // A narrow window needs more distance to show all of it.
    const distance = radius * 2.9 / Math.min(aspect, 1) / zoom;
    const near = Math.max(distance - radius * 4, distance / 50), far = distance + radius * 6, focus = 1 / Math.tan(Math.PI / 8);
    const lens = new Float32Array([focus / aspect, 0, 0, 0, 0, focus, 0, 0, 0, 0, (far + near) / (near - far), -1, 0, 0, 2 * far * near / (near - far), 0]);
    const place = translation([0, 0, -distance]);
    rotate(place, [tilt, 0, 0]);
    rotate(place, [0, turn, 0]);
    return multiply(lens, multiply(place, translation([-(min[0] + max[0]) / 2, -(min[1] + max[1]) / 2, -(min[2] + max[2]) / 2])));
  }

  dispose() {
    const { gl } = this;
    for (const { buffer, texture } of this.meshes) {
      gl.deleteBuffer(buffer);
      gl.deleteTexture(texture);
    }
    gl.deleteBuffer(this.grid.buffer);
    gl.deleteProgram(this.program);
  }
}

/** The ground, with a line for every block. */
function gridLines({ min, max }: Model) {
  const reach = Math.min(Math.ceil(Math.max(-min[0], max[0], -min[2], max[2], 16) / 16 + 0.5), 32) * 16;
  const lines: number[] = [];
  const corner = (x: number, z: number) => lines.push(x, 0, z, 0, 1, 0, 0, 0, 0);
  for (let at = -reach; at <= reach; at += 16) {
    corner(at, -reach); corner(at, reach);
    corner(-reach, at); corner(reach, at);
  }
  return new Float32Array(lines);
}

function load(source: string) {
  return new Promise<HTMLImageElement | null>((resolve) => {
    // Only what is in the file itself.
    if (!source?.startsWith('data:image/')) return resolve(null);
    const image = new Image();
    image.onload = () => resolve(image);
    image.onerror = () => resolve(null);
    image.src = source;
  });
}
