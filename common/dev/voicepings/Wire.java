package dev.voicepings;

import java.io.*;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;

/** Both jars use the same raw plugin messages, without an extra size prefix. */
public final class Wire {
    public static final String REQUEST = "voicepings:request_v1", SYNC = "voicepings:sync_v1";
    public static final int MAX_MARKS = 24, MAX_BYTES = 8192, UNKNOWN_Y = 32767;
    public record Point(int x, int y, int z) {}
    public record Mark(int id, Point point, String author, String mob) {}
    public record Frame(boolean enabled, List<Mark> marks) {
        public static final Frame OFF = new Frame(false, List.of());
    }

    public static byte[] request(Point map) {
        if (map == null) return new byte[]{0}; // Server ray trace
        return ByteBuffer.allocate(13).put((byte)1).putInt(map.x).putInt(map.y).putInt(map.z).array();
    }

    public static Point readRequest(byte[] data) {
        if (data.length == 1 && data[0] == 0) return null;
        if (data.length != 13 || data[0] != 1) throw new IllegalArgumentException();
        var in = ByteBuffer.wrap(data, 1, 12);
        return new Point(in.getInt(), in.getInt(), in.getInt());
    }

    public static byte[] encode(Frame frame) {
        var bytes = new ByteArrayOutputStream();
        try (var out = new DataOutputStream(bytes)) {
            out.writeBoolean(frame.enabled);
            out.writeByte(frame.marks.size());
            for (Mark m : frame.marks) {
                out.writeInt(m.id);
                out.writeInt(m.point.x);
                out.writeInt(m.point.y);
                out.writeInt(m.point.z);
                out.writeUTF(m.author);
                out.writeUTF(m.mob);
            }
        } catch (IOException ex) { throw new UncheckedIOException(ex); }
        return bytes.toByteArray();
    }

    public static Frame decode(byte[] data) throws IOException {
        if (data.length > MAX_BYTES) throw new IOException();
        var in = new DataInputStream(new ByteArrayInputStream(data));
        boolean enabled = in.readBoolean();
        int count = in.readUnsignedByte();
        if (count > MAX_MARKS || (!enabled && count != 0)) throw new IOException();
        var marks = new ArrayList<Mark>(count);
        for (int i = 0; i < count; i++) {
            int id = in.readInt();
            var pos = new Point(in.readInt(), in.readInt(), in.readInt());
            String author = in.readUTF(), mob = in.readUTF();
            if (author.length() > 32 || mob.length() > 64 || Math.abs((long)pos.x) > 30000000
                    || Math.abs((long)pos.z) > 30000000 || Math.abs((long)pos.y) > UNKNOWN_Y) throw new IOException();
            marks.add(new Mark(id, pos, author, mob));
        }
        if (in.available() != 0) throw new IOException();
        return new Frame(enabled, List.copyOf(marks));
    }
}
