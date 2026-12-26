// Paints the terrain that the Atlas map uses, seen from above. One pixel is 8 blocks, as in its file.
// The colours have the order of Ground.java in Atlas. The first one means that nothing is known.
const colors = [null, [62, 112, 128], [134, 152, 78], [86, 112, 58], [66, 94, 68], [118, 138, 70], [152, 124, 86], [134, 128, 120], [92, 88, 92], [222, 202, 152],
  [186, 116, 66], [96, 104, 66], [236, 240, 244], [196, 176, 138], [150, 138, 122], [104, 70, 108], [204, 172, 88]]
const water = 1, road = 13

async function read(url) {
  const answer = await fetch(url)
  if (!answer.ok) throw new Error('terrain ' + answer.status)
  const buffer = await answer.arrayBuffer(), start = new Uint8Array(buffer, 0, 2)
  if (start[0] !== 0x1f || start[1] !== 0x8b) return buffer
  return new Response(new Blob([buffer]).stream().pipeThrough(new DecompressionStream('gzip'))).arrayBuffer()
}

function paint(buffer) {
  const [, x0, z0, width, height, , cells] = new Int32Array(buffer, 0, 8)
  const size = width * height
  const low = new Uint8Array(buffer, 32, size), high = new Uint8Array(buffer, 32 + size, size)
  const depths = new Uint8Array(buffer, 32 + 2 * size, size), grounds = new Uint8Array(buffer, 32 + 3 * size)
  // Every height is stored as the difference to the one before it.
  const heights = new Float32Array(size)
  for (let z = 0, i = 0, above = 0; z < height; z++) {
    let left = above
    for (let x = 0; x < width; x++, i++) {
      const folded = low[i] | high[i] << 8
      left += folded >> 1 ^ -(folded & 1)
      if (!x) above = left
      heights[i] = left / 8
    }
  }
  const pixels = new Uint8ClampedArray(size * 4)
  for (let z = 0, i = 0; z < height; z++) {
    for (let x = 0; x < width; x++, i++) {
      let red = 0, green = 0, blue = 0, weight = 0, wet = 0
      for (let cell = 0; cell < 4; cell++) {
        const kind = grounds[(z * 2 + (cell >> 1)) * cells + x * 2 + (cell & 1)]
        if (!kind) continue
        const color = colors[kind] || colors[2], share = kind === road ? 3 : 1
        if (kind === water) wet++
        red += color[0] * share
        green += color[1] * share
        blue += color[2] * share
        weight += share
      }
      if (!weight) continue
      // Light comes from the north west, deep water is darker.
      const slope = x && z ? (heights[i] - heights[i - 1] + heights[i] - heights[i - width]) / 16 : 0
      const light = wet > 2 ? 1 - Math.min(.4, depths[i] / 160) : Math.min(1.35, Math.max(.6, 1 + slope * .5))
      pixels[i * 4] = red / weight * light
      pixels[i * 4 + 1] = green / weight * light
      pixels[i * 4 + 2] = blue / weight * light
      pixels[i * 4 + 3] = 255
    }
  }
  return {x:x0, z:z0, width, height, pixels}
}

onmessage = async event => {
  try {
    const painted = paint(await read(event.data))
    postMessage(painted, [painted.pixels.buffer])
  } catch (problem) {
    postMessage({problem:problem.message})
  }
}
