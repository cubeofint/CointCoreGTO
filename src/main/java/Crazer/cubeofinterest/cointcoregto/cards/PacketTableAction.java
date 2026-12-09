package Crazer.cubeofinterest.cointcoregto.cards;

import net.minecraft.network.FriendlyByteBuf;
import net.minecraft.resources.ResourceLocation;



/** Board-game action; the server validates table membership, position, ownership and state revision. */
public class PacketTableAction {

    public static final int SELECT = 0, LEAVE = 1, DEAL = 2, DRAW = 3, MOVE = 4, UNDO = 5, FOLD = 6, CALL = 7,
        RAISE = 8, ADD_BOT = 9, REMOVE_BOT = 10, HIT = 11, STAND = 12;

    ResourceLocation dim;
    int x, y, z, action, a, b, c, revision;
    long session;

    public PacketTableAction() {}

    public PacketTableAction(PacketTableState state, int action, int a, int b, int c) {
        dim = state.dim;
        x = state.x;
        y = state.y;
        z = state.z;
        revision = state.revision;
        session = state.session;
        this.action = action;
        this.a = a;
        this.b = b;
        this.c = c;
    }

    static PacketTableAction decode(FriendlyByteBuf buf) {
        PacketTableAction packet = new PacketTableAction();
        packet.read(buf);
        return packet;
    }

    void encode(FriendlyByteBuf buf) {
        buf.writeResourceLocation(dim);
        buf.writeInt(x)
            .writeInt(y)
            .writeInt(z)
            .writeByte(action)
            .writeInt(a)
            .writeInt(b)
            .writeInt(c)
            .writeInt(revision)
            .writeLong(session);
    }

    private void read(FriendlyByteBuf buf) {
        dim = buf.readResourceLocation();
        x = buf.readInt();
        y = buf.readInt();
        z = buf.readInt();
        action = buf.readUnsignedByte();
        a = buf.readInt();
        b = buf.readInt();
        c = buf.readInt();
        revision = buf.readInt();
        session = buf.readLong();
    }

}
