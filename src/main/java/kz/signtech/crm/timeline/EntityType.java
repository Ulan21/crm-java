package kz.signtech.crm.timeline;

/** К каким сущностям привязываются комментарии и история. */
public enum EntityType {
    ORDER("orders"),
    LEAD("leads"),
    CLIENT("clients");

    private final String path;

    EntityType(String path) {
        this.path = path;
    }

    public static EntityType fromPath(String path) {
        for (EntityType t : values()) {
            if (t.path.equals(path)) {
                return t;
            }
        }
        throw new IllegalArgumentException("Неизвестный тип: " + path);
    }
}
