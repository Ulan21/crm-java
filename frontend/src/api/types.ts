export type Section = 'DASHBOARD' | 'ORDERS' | 'LEADS' | 'CHATS' | 'CLIENTS' | 'PRODUCTS' | 'MANAGERS' | 'TRASH'
export type OrderStatus = 'NEW' | 'PROCESSING' | 'AWAITING_PAYMENT' | 'ASSEMBLING' | 'SHIPPING' | 'DONE' | 'CANCELLED'
export type LeadStatus = 'NEW' | 'IN_WORK' | 'CONVERTED' | 'REJECTED'
export type Channel = 'SITE' | 'MOBILE_APP' | 'WHATSAPP' | 'INSTAGRAM' | 'PHONE' | 'MANUAL'
export type DeliveryType = 'PICKUP' | 'COURIER' | 'TRANSPORT_COMPANY'

export interface Page<T> { items: T[]; page: number; size: number; total: number; totalPages?: number }

export interface Manager {
  id: number; login: string; fullName: string; phone?: string
  branchId?: number; branchName?: string; roleCode: string; roleName: string
  sections: Section[]; active: boolean; lastSeenAt?: string
}
export interface TokenResponse {
  accessToken: string; expiresAt: string; refreshToken: string; refreshExpiresAt: string; user: Manager
}
export interface Branch { id: number; code: string; name: string; city: string; active: boolean }
export interface Role { code: string; name: string; allBranches: boolean; sections: Section[] }

export interface OrderSummary {
  id: number; number: string; source: Channel; status: OrderStatus
  clientId: number; clientName: string; clientPhone: string
  managerId?: number; managerName?: string; branchId?: number; branchName?: string
  total: number; paid: boolean; createdAt: string
}
export interface OrderItem { id: number; productId?: number; name: string; price: number; quantity: number; lineTotal: number }
export interface Order extends OrderSummary {
  externalId?: string; allowedTransitions: OrderStatus[]; deliveryType: DeliveryType
  address?: string; customerComment?: string; items: OrderItem[]; updatedAt: string; version: number
}
export interface ItemRequest { productId?: number; name?: string; price?: number; quantity: number }

export interface Lead {
  id: number; externalId?: string; source: Channel; formName?: string; name?: string; phone: string; email?: string
  productName?: string; message?: string; status: LeadStatus; managerId?: number; managerName?: string
  branchId?: number; branchName?: string; clientId?: number; orderId?: number; takenAt?: string; createdAt: string
}
export interface Client {
  id: number; fullName: string; phone: string; email?: string; city?: string
  branchId?: number; branchName?: string; note?: string; createdAt: string; version: number
}
export interface ClientCard { client: Client; ordersCount: number; doneTotal: number; lastOrderAt?: string }
export interface Product {
  id: number; sku: string; name: string; price: number; unit: string; active: boolean; version: number
  externalId?: string; groupName?: string; stock?: number; stockAt?: string
}
export interface SyncRun {
  id: number; kind: 'ONEC_CATALOG' | 'ONEC_STOCK' | 'SITE_RECONCILE'; trigger: string; startedAt: string
  finishedAt?: string; status: 'RUNNING' | 'OK' | 'FAILED'; stats?: string; error?: string
}

export interface Comment { id: number; authorId: number; authorName: string; text: string; createdAt: string }
export interface HistoryEntry { id: number; actorId?: number; action: string; details?: string; createdAt: string }
export interface Revision {
  revision: number; at: string; authorId?: number; authorName?: string; requestId?: string; type: 'ADD' | 'MOD' | 'DEL'
  snapshot: { status: OrderStatus; total: number; paid: boolean; managerId?: number; items: { name: string; price: number; quantity: number }[] }
  changes: string[]
}
export interface Dashboard {
  from: string; to: string; branchId?: number; ordersTotal: number; ordersDone: number
  revenue: number; averageCheck: number
  byStatus: { status: OrderStatus; label: string; count: number; total: number }[]
  topManagers: { managerId: number; managerName: string; doneCount: number; doneTotal: number }[]
  leadsInQueue: number
}
export interface Notification { id: number; eventId: string; eventType: string; channel: string; text: string; createdAt: string }

/** Ошибка API в формате RFC 9457. */
export interface Problem { status: number; code?: string; detail?: string; fields?: Record<string, string> }

// ---------- Чаты (chat-service) ----------
export type MessageStatus = 'PENDING' | 'SENT' | 'DELIVERED' | 'READ' | 'FAILED'
export interface Chat {
  id: number; channelId: number; channelName: string; extChatId: string; group: boolean
  phone?: string; contactName?: string; managerId?: number; managerName?: string; unread: number
  lastMessage?: string; lastDirection?: 'IN' | 'OUT'; lastMessageAt?: string; lastInboundAt?: string
  closed: boolean; waiting: boolean
}
export interface ChatMessage {
  id: number; direction: 'IN' | 'OUT'; kind: 'text' | 'image' | 'video' | 'audio' | 'document'; text: string
  mediaUrl?: string; fileName?: string; status?: MessageStatus; authorName?: string; error?: string; createdAt: string
}
export interface ChatChannel {
  id: number; name: string; branchId?: number; autoAssign: boolean; active: boolean
  managers: { managerId: number; managerName: string; inQueue: boolean }[]
}
