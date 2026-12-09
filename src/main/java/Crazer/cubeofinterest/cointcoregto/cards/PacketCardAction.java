package Crazer.cubeofinterest.cointcoregto.cards;

import net.minecraft.network.FriendlyByteBuf;

/** A move belongs to the table session that supplied the player's hand. */
public record PacketCardAction(long session, int action, int index, int suit, int revision) {
    public static final int OPEN = CardTables.ACTION_OPEN, LEAVE = CardTables.ACTION_LEAVE,
            START = CardTables.ACTION_START, PLAY = CardTables.ACTION_PLAY, DRAW = CardTables.ACTION_DRAW,
            PASS = CardTables.ACTION_PASS, ADD_BOT = CardTables.ACTION_ADD_BOT, REMOVE_BOT = CardTables.ACTION_REMOVE_BOT,
            CALL = CardTables.ACTION_CALL, MODE = CardTables.ACTION_MODE, WATCH = CardTables.ACTION_WATCH,
            JUMP_IN = CardTables.ACTION_JUMP_IN, SEVEN_ZERO = CardTables.ACTION_SEVEN_ZERO, SWAP = CardTables.ACTION_SWAP;

    void encode(FriendlyByteBuf buffer) {
        buffer.writeLong(session);
        buffer.writeByte(action);
        buffer.writeShort(index);
        buffer.writeByte(suit);
        buffer.writeInt(revision);
    }

    static PacketCardAction decode(FriendlyByteBuf buffer) {
        return new PacketCardAction(buffer.readLong(), buffer.readUnsignedByte(), buffer.readShort(), buffer.readByte(), buffer.readInt());
    }
}
