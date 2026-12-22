package kz.signtech.crm.security;

/** Разделы CRM. Доступ к разделу выдаётся через роль, в токене — как authority SECTION_*. */
public enum Section {
    DASHBOARD,
    ORDERS,
    LEADS,
    CHATS,
    CLIENTS,
    PRODUCTS,
    MANAGERS,
    TRASH;

    public String authority() {
        return "SECTION_" + name();
    }
}
