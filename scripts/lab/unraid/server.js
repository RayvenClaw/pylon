// Answers as the API of an Unraid server does, as far as Pylon asks it: with the schema of the real one, which refuses what it
// does not have, and with made-up content that can be changed. GET /reset makes everything as it was.
//   node server.js <schema.graphql> <port> <folder of k.pem and c.pem>
const fs = require('fs')
const https = require('https')
const { buildSchema, parse, validate, GraphQLError, execute } = require('graphql')
const { WebSocketServer } = require('ws')
const { useServer } = require('graphql-ws/use/ws')

const [, , file, port, keys] = process.argv
const sdl = fs.readFileSync(file, 'utf8')
const schema = buildSchema(sdl)
const KEY = 'test-key'
const S = 'srv1:'
const now = () => new Date().toISOString()
const bare = (id) => id.split(':').pop()

function fresh() {
  const knowsPaused = /enum ContainerState \{[^}]*PAUSED/.test(sdl)
  const paused = knowsPaused ? 'PAUSED' : 'EXITED'
  const containers = [
    ['plex', 'RUNNING', 'Up 3 days', 'lscr.io/linuxserver/plex', true],
    ['nextcloud', 'RUNNING', 'Up 2 hours (healthy)', 'nextcloud:latest', false],
    ['postgres', paused, 'Up 2 hours (Paused)', 'postgres:17', false],
    ['backup', 'EXITED', 'Exited (0) 5 hours ago', 'restic/restic', false],
  ].map(([name, state, status, image, update], i) => ({
    id: S + String(i + 1).repeat(64), names: ['/' + name], image, imageId: 'sha256:x', command: 'run', created: 1798000000,
    ports: [{ ip: '0.0.0.0', privatePort: 80, publicPort: 8080 + i, type: 'TCP' }], state, status, hostConfig: { networkMode: 'bridge' },
    autoStart: i < 3, isOrphaned: false, isUpdateAvailable: update, webUiUrl: 'http://192.168.1.5:' + (8080 + i),
  }))
  const vms = [['Windows 11', 'RUNNING'], ['Home Assistant', 'SHUTOFF']].map(([name, state], i) => ({ id: S + 'uuid-' + i, name, state }))
  const disk = (name, type, more = {}) => ({
    id: S + name, idx: 1, name, device: 'sd' + name.slice(-1), size: 15625879500, status: 'DISK_OK', temp: 34, numErrors: 0, fsSize: 16e9, fsFree: 5e9, fsUsed: 11e9,
    type, fsType: 'xfs', transport: 'sata', isSpinning: true, rotational: true, comment: '', ...more,
  })
  const array = {
    id: S + 'array', state: 'STARTED', capacity: { kilobytes: { free: '10000000000', used: '22000000000', total: '32000000000' } },
    parityCheckStatus: { status: 'COMPLETED', progress: 0, speed: '0', date: '2026-12-01T03:00:00.000Z', duration: 86400 },
    boot: disk('flash', 'FLASH', { fsSize: 3e7, fsFree: 2e7, fsUsed: 1e7, fsType: 'vfat', rotational: false }),
    parities: [disk('parity', 'PARITY', { fsSize: null, fsFree: null, fsUsed: null, fsType: null })],
    disks: [disk('disk1', 'DATA'), disk('disk2', 'DATA', { isSpinning: false, temp: null, numErrors: 3 })],
    caches: [disk('cache', 'CACHE', { fsSize: 1e9, fsFree: 5e7, fsUsed: 9.5e8, fsType: 'btrfs', rotational: false, temp: 41 })],
  }
  let notes = [
    ['n1', 'Unraid Disk 2 message', 'Warning [TOWER] - disk 2 has read errors', 'ST16000NM (sdc)', 'WARNING', 'UNREAD'],
    ['n2', 'Unraid Parity check', 'Notice [TOWER] - Parity check finished (0 errors)', 'Duration: 1 day', 'INFO', 'UNREAD'],
    ['n3', 'Docker', 'Old one', '-', 'INFO', 'ARCHIVE'],
  ].map(([id, title, subject, description, importance, type]) => ({ id: S + id, title, subject, description, importance, type, timestamp: '2026-12-31T10:00:00.000Z' }))

  const find = (list, id) => {
    const one = list.find((it) => bare(it.id) === bare(id))
    if (!one) throw new GraphQLError('There is none with this id')
    return one
  }
  const container = (state, status) => ({ id }) => Object.assign(find(containers, id), { state, status })
  const vm = (state) => ({ id }) => {
    const one = find(vms, id)
    if (state) one.state = state
    return true
  }
  const count = (type) => {
    const those = notes.filter((n) => n.type === type)
    const of = (importance) => those.filter((n) => n.importance === importance).length
    return { info: of('INFO'), warning: of('WARNING'), alert: of('ALERT'), total: those.length }
  }
  const overview = () => ({ unread: count('UNREAD'), archive: count('ARCHIVE') })
  const mark = (type) => ({ id }) => Object.assign(find(notes, id), { type })
  const parity = (status, more) => (args) => {
    Object.assign(array.parityCheckStatus, { status }, more)
    return []
  }
  let bytes = 1e9

  const query = {
    me: { id: S + 'k', name: 'phone', description: '', roles: ['ADMIN'] },
    docker: {
      id: S + 'docker', containers: () => containers,
      logs: ({ id }) => ({ containerId: id, lines: [1, 2, 3].map((i) => ({ timestamp: now(), message: `line ${i} of ${find(containers, id).names[0]}` })) }),
    },
    vms: () => ({ id: S + 'vms', domains: vms }),
    array: () => array,
    parityHistory: [
      { date: '2026-12-01T03:00:00.000Z', duration: 86400, speed: '185000000', status: 'COMPLETED', errors: 0 },
      { date: null, duration: 100, speed: 'Unavailable', status: 'CANCELLED', errors: 0 },
    ],
    metrics: () => ({
      id: S + 'metrics', cpu: { id: 'cpu', percentTotal: 20 + Math.random() * 20 }, memory: { id: 'memory', total: 67e9, available: 40e9, swapTotal: 0, swapUsed: 0 },
      network: () => {
        bytes += 5e6
        return ['eth0', 'br0', 'lo', 'veth12'].map((name) => ({ id: name, name, operstate: 'up', bytesReceived: bytes, bytesSent: Math.floor(bytes / 3), receiveErrors: 0, transmitErrors: 0 }))
      },
      temperature: {
        id: 'temperature',
        sensors: [['CPU', 'CPU_PACKAGE', 55, 'NORMAL'], ['nvme0', 'NVME', 72, 'WARNING']]
          .map(([name, type, value, status]) => ({ id: name, name, type, current: { value, unit: 'CELSIUS', timestamp: now(), status } })),
      },
    }),
    info: () => ({
      id: S + 'info', os: { id: 'os', hostname: 'Tower', uptime: new Date(Date.now() - 9e8).toISOString(), kernel: '6.12.54-Unraid' },
      cpu: { id: 'cpu', brand: 'Core i5-13500', cores: 14, threads: 20 }, versions: { id: 'versions', core: { unraid: '7.2.3', api: '4.29.2' } },
      networkInterfaces: [
        { id: 'eth0', name: 'eth0', macAddress: 'aa:bb', speed: 2500, ipAddress: '192.168.1.5', virtual: false, operstate: 'up' },
        { id: 'br0', name: 'br0', speed: 2500, virtual: true, operstate: 'up' },
      ],
    }),
    notifications: () => ({
      id: S + 'notifications', overview,
      list: ({ filter: f }) => notes.filter((n) => n.type === f.type && (!f.importance || n.importance === f.importance)).slice(f.offset, f.offset + f.limit),
    }),
    shares: [
      { id: S + 'appdata', name: 'appdata', comment: 'application data', free: 5e7, used: 9e8, size: 0, cache: true },
      { id: S + 'media', name: 'media', comment: '', free: 1e10, used: 2.1e10, size: 0, cache: false },
    ],
    disks: [{ id: S + 'd1', name: 'ST16000NM001G', device: '/dev/sdb', vendor: 'Seagate', size: 16000900661248, interfaceType: 'SATA', smartStatus: 'OK', temperature: 34, serialNum: 'ZL2', firmwareRevision: 'SB30', isSpinning: true }],
    upsDevices: [{ id: 'ups1', name: 'Back-UPS', model: 'APC', status: 'ONLINE', battery: { chargeLevel: 100, estimatedRuntime: 1830, health: 'Good' }, power: { loadPercentage: 23, currentPower: 120, inputVoltage: 231, outputVoltage: 231 } }],
    logFiles: [{ name: 'docker.log', path: '/var/log/docker.log', size: 5000, modifiedAt: now() }, { name: 'syslog', path: '/var/log/syslog', size: 90000, modifiedAt: now() }],
    logFile: ({ path }) => ({ path, content: 'Jan 1 Tower kernel: hello\nJan 1 Tower emhttpd: world\n', totalLines: 2, startLine: 1 }),
  }
  const mutation = {
    docker: {
      start: container('RUNNING', 'Up 1 second'), stop: container('EXITED', 'Exited (0) 1 second ago'), restart: container('RUNNING', 'Up 1 second'),
      pause: container(paused, 'Up 1 second (Paused)'), unpause: container('RUNNING', 'Up 1 second'),
      // it is made anew, and has another id after that
      updateContainer: ({ id }) => Object.assign(find(containers, id), { isUpdateAvailable: false, id: S + 'f'.repeat(64) }),
      updateAllContainers: () => containers.filter((c) => c.isUpdateAvailable).map((c) => Object.assign(c, { isUpdateAvailable: false })),
      removeContainer: ({ id }) => containers.splice(containers.indexOf(find(containers, id)), 1).length === 1,
    },
    vm: { start: vm('RUNNING'), stop: vm('SHUTOFF'), forceStop: vm('SHUTOFF'), pause: vm('PAUSED'), resume: vm('RUNNING'), reboot: vm(), reset: vm() },
    array: { setState: ({ input }) => Object.assign(array, { state: input.desiredState === 'START' ? 'STARTED' : 'STOPPED' }) },
    parityCheck: { start: parity('RUNNING', { progress: 12, speed: '180' }), pause: parity('PAUSED'), resume: parity('RUNNING'), cancel: parity('CANCELLED') },
    archiveNotification: mark('ARCHIVE'),
    unreadNotification: mark('UNREAD'),
    archiveAll: () => {
      notes.forEach((n) => (n.type = 'ARCHIVE'))
      return overview()
    },
    deleteNotification: ({ id }) => {
      notes = notes.filter((n) => bare(n.id) !== bare(id))
      return overview()
    },
    deleteArchivedNotifications: () => {
      notes = notes.filter((n) => n.type !== 'ARCHIVE')
      return overview()
    },
  }
  return { query, mutation, containers }
}

let all = fresh()

const server = https.createServer({ key: fs.readFileSync(`${keys}/k.pem`), cert: fs.readFileSync(`${keys}/c.pem`) }, (request, response) => {
  let body = ''
  const send = (code, what) => {
    response.writeHead(code, { 'content-type': 'application/json' })
    response.end(JSON.stringify(what))
  }
  request.on('data', (d) => (body += d))
  request.on('end', async () => {
    if (request.url === '/reset') {
      all = fresh()
      return send(200, {})
    }
    if (request.url !== '/graphql' || request.method !== 'POST') return send(404, {})
    // as the real one does: said in the answer, not by HTTP
    if (request.headers['x-api-key'] !== KEY) return send(200, { data: null, errors: [{ message: 'API key validation failed', extensions: { code: 'UNAUTHENTICATED' } }] })
    const { query, variables } = JSON.parse(body)
    const document = parse(query)
    const wrong = validate(schema, document)
    if (wrong.length) {
      console.log('refused:', wrong.map((e) => e.message).join(' | '))
      return send(400, { errors: wrong.map((e) => ({ message: e.message, extensions: { code: 'GRAPHQL_VALIDATION_FAILED' } })) })
    }
    const answer = await execute({ schema, document, rootValue: all[document.definitions[0].operation], variableValues: variables })
    if (answer.errors) console.log('failed:', JSON.stringify(answer.errors))
    send(200, answer)
  })
})

async function* measured() {
  while (true) {
    for (const c of all.containers.filter((c) => c.state === 'RUNNING')) {
      yield { dockerContainerStats: { id: c.id, cpuPercent: Math.random() * 30, memUsage: '1.2GiB / 62.5GiB', memPercent: 1.9, netIO: '10MB / 3MB', blockIO: '1GB / 2GB' } }
    }
    await new Promise((over) => setTimeout(over, 1000))
  }
}

useServer(
  { schema, onConnect: (c) => c.connectionParams?.['x-api-key'] === KEY, roots: { subscription: { dockerContainerStats: measured } } },
  new WebSocketServer({ server, path: '/graphql' }),
)
server.listen(+port, () => console.log('listens on', port))
