// Имитация рабочего дня, чтобы на дашбордах Grafana было что смотреть:
// node scripts/simulate.mjs [минут]   (BASE=http://localhost:8080 — через gateway)
const BASE = process.env.BASE ?? 'http://localhost:8080'
const MINUTES = Number(process.argv[2] ?? 10)
const WEBHOOK = process.env.WEBHOOK_SECRET ?? 'dev-webhook-secret'

async function call(method, path, body, token, headers = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}), ...headers },
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  return { status: res.status, data: text ? JSON.parse(text) : undefined }
}
const login = async (l, p) => (await call('POST', '/api/auth/login', { login: l, password: p })).data?.accessToken
const sleep = ms => new Promise(r => setTimeout(r, ms))
const pick = a => a[Math.floor(Math.random() * a.length)]

const managers = { ALA: ['aidana', 'erlan'], AST: ['bolat'], SHY: ['saule'] }
const tokens = {}
async function token(name) {
  if (!tokens[name] || tokens[name].at < Date.now() - 10 * 60_000) tokens[name] = { t: await login(name, 'password1'), at: Date.now() }
  return tokens[name].t
}
const products = (await call('GET', '/api/products?size=50', null, await token('aidana'))).data.items.map(p => p.id)
const names = ['Гульнара', 'Данияр', 'Асель', 'Тимур', 'Мадина', 'Нурлан', 'Айгерим', 'Ержан', 'Алия', 'Санжар']
const next = { NEW: 'PROCESSING', PROCESSING: pick(['ASSEMBLING', 'AWAITING_PAYMENT']), AWAITING_PAYMENT: 'ASSEMBLING', ASSEMBLING: 'SHIPPING', SHIPPING: 'DONE' }

const end = Date.now() + MINUTES * 60_000
let tick = 0
console.log(`Имитация на ${MINUTES} мин…`)
while (Date.now() < end) {
  tick++
  const branch = pick(['ALA', 'ALA', 'ALA', 'AST', 'SHY'])
  const t = await token(pick(managers[branch]))
  const r = Math.random()
  if (r < 0.3) {
    // менеджер оформляет заказ
    await call('POST', '/api/orders', {
      client: { name: pick(names), phone: `8705${String(Math.floor(Math.random() * 1e7)).padStart(7, '0')}` },
      source: pick(['PHONE', 'WHATSAPP', 'MANUAL', 'INSTAGRAM']),
      items: [{ productId: pick(products), quantity: 1 + Math.floor(Math.random() * 5) }],
    }, t)
  } else if (r < 0.45) {
    // заказ или заявка с сайта
    const lead = Math.random() < 0.6
    await call('POST', lead ? '/api/integration/site/leads' : '/api/integration/site/orders', lead
      ? { externalId: `sim-${Date.now()}-${tick}`, name: pick(names), phone: '87011234567', branchCode: branch, formName: 'Обратный звонок' }
      : { externalId: `sim-${Date.now()}-${tick}`, customerName: pick(names), phone: '87011234567', branchCode: branch,
          items: [{ name: 'LED-модуль', sku: 'LED-P10-RED', price: 12500, quantity: 4 }] },
      null, { 'X-Webhook-Secret': WEBHOOK })
  } else if (r < 0.55) {
    // берут заявку из очереди и оформляют
    const lead = (await call('POST', '/api/leads/queue/next', null, t)).data
    if (lead?.id) {
      if (Math.random() < 0.7) await call('POST', `/api/leads/${lead.id}/convert`, { items: [{ productId: pick(products), quantity: 2 }] }, t)
      else await call('POST', `/api/leads/${lead.id}/reject`, { reason: 'Не дозвонились' }, t)
    }
  } else {
    // двигают свои заказы по статусам
    const list = (await call('GET', '/api/orders?size=20&status=NEW&status=PROCESSING&status=AWAITING_PAYMENT&status=ASSEMBLING&status=SHIPPING', null, t)).data
    const o = list?.items?.length ? pick(list.items) : null
    if (o) {
      if (Math.random() < 0.06) await call('POST', `/api/orders/${o.id}/status`, { status: 'CANCELLED', reason: 'Клиент передумал' }, t)
      else {
        const to = o.status === 'PROCESSING' ? pick(['ASSEMBLING', 'AWAITING_PAYMENT']) : next[o.status]
        if (to === 'DONE' || to === 'ASSEMBLING') await call('POST', `/api/orders/${o.id}/paid`, { paid: true }, t)
        if (to) await call('POST', `/api/orders/${o.id}/status`, { status: to }, t)
      }
    }
    await call('GET', '/api/dashboard', null, t)
  }
  if (tick % 40 === 0) await call('POST', '/api/auth/login', { login: 'intruder', password: 'wrong' }) // неудачный вход для графика
  await sleep(400 + Math.random() * 800)
}
console.log(`Готово: ${tick} действий`)
