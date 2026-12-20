package ru.spark108.corechat;

/** Immutable channel descriptor. IDs are stable across the two sides. */
public final class Channel {
    public static final Channel SYSTEM = new Channel("system", "Система");
    public static final Channel WORLD = new Channel("world", "Мир");
    public static final Channel LOCAL = new Channel("local", "Локальный");

    public final String id;
    public final String label;

    Channel(String id, String label) {
        this.id = id;
        this.label = label;
    }

    @Override public boolean equals(Object other) {
        return other instanceof Channel && id.equals(((Channel) other).id);
    }

    @Override public int hashCode() { return id.hashCode(); }
    @Override public String toString() { return id; }
}
