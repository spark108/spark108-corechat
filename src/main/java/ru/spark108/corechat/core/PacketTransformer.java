package ru.spark108.corechat.core;

import net.minecraft.launchwrapper.IClassTransformer;
import org.apache.logging.log4j.LogManager;
import org.objectweb.asm.ClassReader;
import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Opcodes;
import org.objectweb.asm.tree.AbstractInsnNode;
import org.objectweb.asm.tree.ClassNode;
import org.objectweb.asm.tree.FieldInsnNode;
import org.objectweb.asm.tree.FieldNode;
import org.objectweb.asm.tree.InsnList;
import org.objectweb.asm.tree.MethodInsnNode;
import org.objectweb.asm.tree.MethodNode;
import org.objectweb.asm.tree.VarInsnNode;

/** Leave packet framing, buffer calls and all other component serializers untouched. */
public final class PacketTransformer implements IClassTransformer {
    private static final String PACKET = "net.minecraft.network.play.server.S02PacketChat";
    private static final String SERIALIZER = "net/minecraft/util/IChatComponent$Serializer";
    private static final String CODEC = "ru/spark108/corechat/PacketCodec";
    private static final String COMPONENT = "Lnet/minecraft/util/IChatComponent;";
    private static final String CHANNEL = "Lru/spark108/corechat/Channel;";
    private static final String FIELD = "spark108corechat$channel";

    @Override
    public byte[] transform(String name, String transformedName, byte[] bytes) {
        if (bytes == null || !PACKET.equals(transformedName)) return bytes;
        try {
            ClassNode type = new ClassNode();
            new ClassReader(bytes).accept(type, 0);
            boolean read = false, write = false, capture = false;
            for (MethodNode method : type.methods) {
                // Both public outgoing constructors pass through (component, boolean).
                // The no-arg network constructor must not inspect the receiving thread.
                if ("<init>".equals(method.name) && ("(" + COMPONENT + "Z)V").equals(method.desc)) {
                    for (AbstractInsnNode insn : method.instructions.toArray()) {
                        if (insn.getOpcode() != Opcodes.RETURN) continue;
                        InsnList save = new InsnList();
                        save.add(new VarInsnNode(Opcodes.ALOAD, 0));
                        save.add(new VarInsnNode(Opcodes.ALOAD, 1));
                        save.add(new MethodInsnNode(Opcodes.INVOKESTATIC, CODEC, "capture",
                                "(" + COMPONENT + ")" + CHANNEL, false));
                        save.add(new FieldInsnNode(Opcodes.PUTFIELD, type.name, FIELD, CHANNEL));
                        method.instructions.insertBefore(insn, save);
                        capture = true;
                    }
                }
                if (!"(Lnet/minecraft/network/PacketBuffer;)V".equals(method.desc)) continue;
                for (AbstractInsnNode insn : method.instructions.toArray()) {
                    if (insn.getOpcode() != Opcodes.INVOKESTATIC) continue;
                    MethodInsnNode call = (MethodInsnNode) insn;
                    if (!SERIALIZER.equals(call.owner)) continue;
                    if ("func_150696_a".equals(call.name)
                            && "(Lnet/minecraft/util/IChatComponent;)Ljava/lang/String;".equals(call.desc)) {
                        method.instructions.insertBefore(call, new VarInsnNode(Opcodes.ALOAD, 0));
                        method.instructions.insertBefore(call, new FieldInsnNode(Opcodes.GETFIELD, type.name, FIELD, CHANNEL));
                        call.owner = CODEC;
                        call.name = "encode";
                        call.desc = "(" + COMPONENT + CHANNEL + ")Ljava/lang/String;";
                        write = true;
                    } else if ("func_150699_a".equals(call.name)
                            && "(Ljava/lang/String;)Lnet/minecraft/util/IChatComponent;".equals(call.desc)) {
                        call.owner = CODEC;
                        call.name = "decode";
                        read = true;
                    }
                }
            }
            if (!read || !write || !capture) {
                LogManager.getLogger("Spark108CoreChat").warn("Unrecognized S02PacketChat. Using vanilla packet.");
                return bytes;
            }
            type.fields.add(new FieldNode(Opcodes.ACC_PRIVATE | Opcodes.ACC_TRANSIENT | Opcodes.ACC_SYNTHETIC,
                    FIELD, CHANNEL, null, null));
            ClassWriter writer = new ClassWriter(ClassWriter.COMPUTE_MAXS);
            type.accept(writer);
            return writer.toByteArray();
        } catch (RuntimeException error) {
            LogManager.getLogger("Spark108CoreChat").warn("Could not instrument S02PacketChat", error);
            return bytes;
        }
    }
}
