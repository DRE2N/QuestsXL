/** A heatmap on the terrain of Atlas, which can be moved and zoomed. */
export class HeatMap {
  constructor(canvas, onTip) {
    this.canvas = canvas
    this.onTip = onTip
    this.cells = []
    this.merged = new Map()
    this.view = {x:0, z:0, scale:8} // the place in the middle and the blocks per pixel
    this.moved = false
    const worker = this.worker = new Worker(new URL('./terrain.js', import.meta.url), {type:'module'})
    worker.onmessage = ({data}) => {
      worker.terminate()
      if (data.problem) return void (this.canvas.dataset.terrain = 'missing')
      this.terrain = data
      this.picture = document.createElement('canvas')
      this.picture.width = data.width
      this.picture.height = data.height
      this.picture.getContext('2d').putImageData(new ImageData(data.pixels, data.width, data.height), 0, 0)
      this.canvas.dataset.terrain = 'ready'
      this.draw()
    }
    worker.postMessage('/api/insights/terrain')
    this.resizes = new ResizeObserver(() => this.draw())
    this.resizes.observe(canvas)
    this.listen()
  }

  close() {
    this.worker.terminate()
    this.resizes.disconnect()
    cancelAnimationFrame(this.next)
  }

  listen() {
    let from = null
    this.canvas.onpointerdown = event => {
      from = {x:event.clientX, y:event.clientY, view:{...this.view}}
      this.canvas.setPointerCapture(event.pointerId)
    }
    this.canvas.onpointerup = this.canvas.onpointercancel = () => from = null
    this.canvas.onpointerleave = () => this.onTip(null)
    this.canvas.onpointermove = event => {
      if (from) {
        this.onTip(null)
        this.moved = true
        this.view = {...from.view, x:from.view.x - (event.clientX - from.x) * from.view.scale, z:from.view.z - (event.clientY - from.y) * from.view.scale}
        return this.draw()
      }
      const {x, z} = this.place(event), size = this.size, column = Math.floor(x / size), line = Math.floor(z / size)
      this.onTip(event, column * size, line * size, size, this.merged.get(column + ',' + line) || 0)
    }
    this.canvas.addEventListener('wheel', event => {
      event.preventDefault()
      this.zoom(Math.exp(Math.sign(event.deltaY) * .25), this.place(event))
    }, {passive:false})
    this.canvas.onkeydown = event => {
      const step = {ArrowLeft:[-1, 0], ArrowRight:[1, 0], ArrowUp:[0, -1], ArrowDown:[0, 1]}[event.key]
      if (event.key === '+') this.zoom(.7)
      else if (event.key === '-') this.zoom(1.4)
      else if (step) {
        this.moved = true
        this.view.x += step[0] * 60 * this.view.scale
        this.view.z += step[1] * 60 * this.view.scale
        this.draw()
      } else return
      event.preventDefault()
    }
  }

  place(event) {
    const box = this.canvas.getBoundingClientRect()
    return {x:this.view.x + (event.clientX - box.left - box.width / 2) * this.view.scale, z:this.view.z + (event.clientY - box.top - box.height / 2) * this.view.scale}
  }

  /** The place stays where it is on the screen. */
  zoom(factor, place = this.view) {
    const scale = Math.min(40, Math.max(.5, this.view.scale * factor)), change = scale / this.view.scale
    this.view = {x:place.x + (this.view.x - place.x) * change, z:place.z + (this.view.z - place.z) * change, scale}
    this.moved = true
    this.draw()
  }

  show(left, top, right, bottom) {
    const {clientWidth:width, clientHeight:height} = this.canvas
    this.view = {x:(left + right) / 2, z:(top + bottom) / 2, scale:Math.min(40, Math.max(1, (right - left) / width, (bottom - top) / height))}
    this.draw()
  }

  showData() {
    this.moved = false
    if (!this.cells.length) return this.showWorld()
    const xs = this.cells.map(cell => cell.x), zs = this.cells.map(cell => cell.z), space = 200
    this.show(Math.min(...xs) - space, Math.min(...zs) - space, Math.max(...xs) + space, Math.max(...zs) + space)
  }

  showWorld() {
    const {x, z, width, height} = this.terrain || {x:-8192, z:-8192, width:2560, height:2240}
    this.show(x, z, x + width * 8, z + height * 8)
  }

  set(cells) {
    this.cells = cells
    // Somebody who looks at a place wants to stay there when the filter changes.
    if (this.moved) this.draw()
    else this.showData()
  }

  draw() {
    this.next ||= requestAnimationFrame(() => {
      this.next = null
      this.paint()
    })
  }

  paint() {
    const {canvas, view, terrain} = this, sharp = devicePixelRatio || 1, width = canvas.clientWidth, height = canvas.clientHeight
    if (!width) return
    canvas.width = width * sharp
    canvas.height = height * sharp
    const brush = canvas.getContext('2d')
    brush.scale(sharp, sharp)
    const toX = x => (x - view.x) / view.scale + width / 2, toY = z => (z - view.z) / view.scale + height / 2
    if (terrain) {
      brush.imageSmoothingEnabled = view.scale > 2
      brush.filter = 'saturate(.55)'
      brush.drawImage(this.picture, toX(terrain.x), toY(terrain.z), terrain.width * 8 / view.scale, terrain.height * 8 / view.scale)
      brush.filter = 'none'
      // The land steps back, so the data is what one sees first.
      brush.globalAlpha = .35
      brush.fillStyle = getComputedStyle(canvas).getPropertyValue('--surface')
      brush.fillRect(0, 0, width, height)
    }
    const ramp = getComputedStyle(canvas).getPropertyValue('--heat').split(',')
    // A square has to stay visible from far away, so several become one.
    this.size = 16
    while (this.size / view.scale < 5) this.size *= 2
    this.merged = new Map()
    let highest = 0
    for (const cell of this.cells) {
      const key = Math.floor(cell.x / this.size) + ',' + Math.floor(cell.z / this.size), value = (this.merged.get(key) || 0) + cell.value
      this.merged.set(key, value)
      highest = Math.max(highest, value)
    }
    const lowest = Math.log1p(Math.min(...this.merged.values())), range = Math.log1p(highest) - lowest || 1
    brush.globalAlpha = .8
    const side = this.size / view.scale
    for (const [key, value] of this.merged) {
      const [column, line] = key.split(',').map(Number), x = toX(column * this.size), y = toY(line * this.size)
      if (x < -side || y < -side || x > width || y > height) continue
      // Towns are a thousand times busier than the wilderness, so the scale is logarithmic.
      brush.fillStyle = ramp[Math.min(ramp.length - 1, Math.floor((Math.log1p(value) - lowest) / range * ramp.length))]
      brush.fillRect(x, y, side, side)
    }
    this.onScale?.(highest, this.size)
  }
}
