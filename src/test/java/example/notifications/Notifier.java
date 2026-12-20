package example.notifications;

import net.minecraft.network.Packet;
import net.minecraft.util.IChatComponent;

/** Simulate third-party mod calls into both standard outbound packet constructors. */
public final class Notifier {
    public static Packet nearby(Class<? extends Packet> packet, IChatComponent message) throws Exception {
        return packet.getConstructor(IChatComponent.class).newInstance(message);
    }

    public static Packet broadcast(Class<? extends Packet> packet, IChatComponent message) throws Exception {
        return packet.getConstructor(IChatComponent.class, boolean.class).newInstance(message, true);
    }
}
