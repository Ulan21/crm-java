import type { Channel, DeliveryType, LeadStatus, OrderStatus } from '../api/types'

const money = new Intl.NumberFormat('ru-RU', { maximumFractionDigits: 0 })
export const fmtMoney = (v?: number | null) => (v == null ? '—' : `${money.format(v)} ₸`)

const dt = new Intl.DateTimeFormat('ru-RU', { day: '2-digit', month: '2-digit', hour: '2-digit', minute: '2-digit', timeZone: 'Asia/Almaty' })
export const fmtDate = (v?: string | null) => (v ? dt.format(new Date(v)) : '—')

export const fmtPhone = (p?: string) =>
  p && p.length === 11 ? `+${p[0]} ${p.slice(1, 4)} ${p.slice(4, 7)}-${p.slice(7, 9)}-${p.slice(9)}` : (p ?? '')

export const orderStatusLabel: Record<OrderStatus, string> = {
  NEW: 'Новый', PROCESSING: 'В работе', AWAITING_PAYMENT: 'Ждёт оплату', ASSEMBLING: 'Сборка',
  SHIPPING: 'Доставка', DONE: 'Выполнен', CANCELLED: 'Отменён',
}
export const leadStatusLabel: Record<LeadStatus, string> = {
  NEW: 'В очереди', IN_WORK: 'В работе', CONVERTED: 'Заказ', REJECTED: 'Отклонена',
}
export const channelLabel: Record<Channel, string> = {
  SITE: 'Сайт', MOBILE_APP: 'Приложение', WHATSAPP: 'WhatsApp', INSTAGRAM: 'Instagram', PHONE: 'Звонок', MANUAL: 'Вручную',
}
export const deliveryLabel: Record<DeliveryType, string> = {
  PICKUP: 'Самовывоз', COURIER: 'Курьер', TRANSPORT_COMPANY: 'Транспортная компания',
}
export const historyLabel: Record<string, string> = {
  created: 'Создан', updated: 'Изменён', status_changed: 'Статус', items_changed: 'Состав', assigned: 'Ответственный',
  paid: 'Оплачен', unpaid: 'Оплата снята', deleted: 'В корзину', restored: 'Восстановлен', comment_added: 'Комментарий',
  taken: 'Взята в работу', released: 'Возвращена в очередь', rejected: 'Отклонена', converted: 'Оформлен заказ',
  branch_changed: 'Филиал',
}
