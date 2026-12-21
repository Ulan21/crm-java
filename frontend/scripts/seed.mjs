// Демо-данные для локального стенда: node scripts/seed.mjs (BASE=http://localhost:8080 ADMIN_PASSWORD=admin12345)
const BASE = process.env.BASE ?? 'http://localhost:8080'
const WEBHOOK = process.env.WEBHOOK_SECRET ?? 'dev-webhook-secret'

async function call(method, path, body, token, headers = {}) {
  const res = await fetch(BASE + path, {
    method,
    headers: { 'Content-Type': 'application/json', ...(token ? { Authorization: `Bearer ${token}` } : {}), ...headers },
    body: body ? JSON.stringify(body) : undefined,
  })
  const text = await res.text()
  if (!res.ok && res.status !== 409) throw new Error(`${method} ${path} → ${res.status} ${text}`)
  return text ? JSON.parse(text) : undefined
}
const login = async (l, p) => (await call('POST', '/api/auth/login', { login: l, password: p })).accessToken

const admin = await login('admin', process.env.ADMIN_PASSWORD ?? 'admin12345')
const branches = await call('GET', '/api/branches', null, admin)
const branch = code => branches.find(b => b.code === code).id

const products = [
  ['LED-P10-RED', 'LED-модуль P10 красный', 12500], ['LED-P4-RGB', 'LED-модуль P4 полноцвет', 28900],
  ['LED-P2.5', 'LED-модуль P2.5 интерьерный', 41500], ['PSU-5V-40A', 'Блок питания 5V 40A', 9800],
  ['CTRL-HD-W60', 'Контроллер HD-W60', 21000], ['FRAME-AL', 'Профиль алюминиевый, м', 3200],
  ['ACR-3MM', 'Акрил 3 мм, лист', 18500], ['LETTER-VOL', 'Объёмная буква с подсветкой, см', 950],
  ['NEON-FLEX', 'Гибкий неон, м', 4300], ['CNC-CUT', 'Фрезеровка, час', 15000],
]
const productIds = []
for (const [sku, name, price] of products) {
  const p = await call('POST', '/api/products', { sku, name, price }, admin)
  if (p?.id) productIds.push(p.id)
}
if (!productIds.length) {
  for (const p of (await call('GET', '/api/products?size=50', null, admin)).items) productIds.push(p.id)
}

const staff = [
  ['aidana', 'Айдана Сериккызы', 'MANAGER', 'ALA'], ['erlan', 'Ерлан Мухамедов', 'MANAGER', 'ALA'],
  ['bolat', 'Болат Ахметов', 'MANAGER', 'AST'], ['saule', 'Сауле Жумабаева', 'MANAGER', 'SHY'],
  ['head', 'Руслан Каримов', 'HEAD', null],
]
for (const [login, fullName, roleCode, code] of staff) {
  await call('POST', '/api/managers', { login, password: 'password1', fullName, roleCode, branchId: code ? branch(code) : undefined }, admin)
}
const tokens = { ALA: await login('aidana', 'password1'), AST: await login('bolat', 'password1'), SHY: await login('saule', 'password1') }

const names = ['Гульнара', 'Данияр', 'Асель', 'Тимур', 'Мадина', 'Нурлан', 'Айгерим', 'Ержан', 'Алия', 'Санжар', 'Жанна', 'Арман']
const pick = arr => arr[Math.floor(Math.random() * arr.length)]
const flows = [[], ['PROCESSING'], ['PROCESSING', 'AWAITING_PAYMENT'], ['PROCESSING', 'ASSEMBLING'],
  ['PROCESSING', 'ASSEMBLING', 'SHIPPING'], ['PROCESSING', 'ASSEMBLING', 'DONE'], ['PROCESSING', 'ASSEMBLING', 'DONE'],
  ['PROCESSING', 'ASSEMBLING', 'SHIPPING', 'DONE'], ['CANCELLED']]

let n = 0
for (const code of ['ALA', 'ALA', 'ALA', 'AST', 'AST', 'SHY']) {
  for (let i = 0; i < 4; i++) {
    const token = tokens[code]
    const items = Array.from({ length: 1 + (n % 3) }, () => ({ productId: pick(productIds), quantity: 1 + Math.floor(Math.random() * 6) }))
    const order = await call('POST', '/api/orders', {
      client: { name: pick(names), phone: `8701${String(1000000 + n * 7919).slice(-7)}` },
      deliveryType: n % 2 ? 'COURIER' : 'PICKUP', address: n % 2 ? `ул. Абая ${10 + n}` : undefined, items,
    }, token)
    const flow = pick(flows)
    for (const status of flow) {
      if (status === 'DONE') await call('POST', `/api/orders/${order.id}/paid`, { paid: true }, token)
      await call('POST', `/api/orders/${order.id}/status`, { status, reason: status === 'CANCELLED' ? 'Клиент передумал' : undefined }, token)
    }
    if (n % 5 === 0) await call('POST', `/api/orders/${order.id}/comments`, { text: 'Клиент просил перезвонить после 18:00' }, token)
    n++
  }
}

// Заказ и заявки «с сайта» — через вебхук, как в жизни
await call('POST', '/api/integration/site/orders', {
  externalId: `site-${Date.now()}`, customerName: 'Мадина', phone: '87075554433', branchCode: 'ALA', deliveryType: 'COURIER',
  address: 'пр. Достык 105', comment: 'Позвоните перед доставкой',
  items: [{ sku: 'LED-P4-RGB', name: 'LED-модуль P4', price: 28900, quantity: 8 }, { sku: 'CTRL-HD-W60', name: 'Контроллер', price: 21000, quantity: 1 }],
}, null, { 'X-Webhook-Secret': WEBHOOK })
const forms = [['Обратный звонок', 'LED-экран для фасада'], ['Расчёт стоимости', 'Объёмные буквы'], ['Вопрос по товару', 'Гибкий неон'],
  ['Обратный звонок', null], ['Расчёт стоимости', 'Световой короб'], ['Вопрос по товару', 'LED-модуль P10']]
let k = 0
for (const code of ['ALA', 'ALA', 'ALA', 'ALA', 'AST', 'SHY', 'ALA']) {
  const [formName, productName] = forms[k % forms.length]
  await call('POST', '/api/integration/site/leads', {
    externalId: `form-${Date.now()}-${k}`, name: pick(names), phone: `8702${String(2000000 + k * 3331).slice(-7)}`,
    branchCode: code, formName, productName,
  }, null, { 'X-Webhook-Secret': WEBHOOK })
  k++
}
console.log(`Готово: ${productIds.length} товаров, ${staff.length} сотрудников, ${n + 1} заказов, ${k} заявок`)
console.log('Входы: admin / admin12345, aidana / password1 (менеджер Алматы), head / password1 (руководитель)')
