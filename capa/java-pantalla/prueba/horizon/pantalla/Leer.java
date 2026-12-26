package horizon.pantalla;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.IOException;

/** Escribe con palabras lo que anotó el apuntador, para poder leerlo. */
final class Leer {
    private Leer() { }

    static String todo(byte[] b) throws IOException {
        var d = new DataInputStream(new ByteArrayInputStream(b));
        StringBuilder r = new StringBuilder();
        while (d.available() > 0) {
            r.append("  ");
            switch (d.readByte()) {
                case Apunte.TEXTURA -> { r.append("textura ").append(s(d)).append(" en ").append(n(d, 4)).append(" desde ").append(d.readFloat()).append(' ').append(d.readFloat()).append(" trozo ").append(n(d, 2)).append(" de ").append(n(d, 2)); d.readInt(); }
                case Apunte.FIGURA -> { r.append("figura ").append(s(d)).append(" en ").append(n(d, 4)); d.readInt(); if (d.readByte() == 1) r.append(" parte ").append(n(d, 4)); }
                case Apunte.RECTANGULO -> r.append("rectángulo ").append(n(d, 4)).append(" color ").append(Integer.toHexString(d.readInt()));
                case Apunte.DEGRADADO -> r.append("degradado ").append(n(d, 6));
                case Apunte.TEXTO -> { r.append("texto ").append(texto(d)).append(" en ").append(n(d, 2)).append(" color ").append(Integer.toHexString(d.readInt())); d.readByte(); }
                case Apunte.ITEM -> r.append("ítem ").append(s(d)).append(" x").append(n(d, 3));
                case Apunte.POSE -> { r.append("pose"); for (int i = 0; i < 5; i++) r.append(' ').append(d.readFloat()); }
                case Apunte.SIN_POSE -> r.append("fin pose");
                case Apunte.RECORTE -> r.append("recorte ").append(n(d, 4));
                case Apunte.SIN_RECORTE -> r.append("fin recorte");
                case Apunte.GLOBO -> { r.append("globo"); for (int i = d.readInt(); i > 0; i--) r.append(" [").append(texto(d)).append(']'); }
                default -> throw new IOException("no se entiende: " + r);
            }
            r.append('\n');
        }
        return r.toString();
    }

    private static String s(DataInputStream d) throws IOException { return new String(d.readNBytes(d.readInt()), java.nio.charset.StandardCharsets.UTF_8); }

    private static String n(DataInputStream d, int cuantos) throws IOException {
        StringBuilder r = new StringBuilder();
        for (int i = 0; i < cuantos; i++) r.append(i == 0 ? "" : ",").append(d.readInt());
        return r.toString();
    }

    private static String texto(DataInputStream d) throws IOException {
        StringBuilder r = new StringBuilder();
        if (d.readByte() == 1) {
            r.append('{').append(s(d));
            s(d);
            for (int i = d.readInt(); i > 0; i--) r.append(' ').append(texto(d));
            r.append('}');
        } else r.append('"').append(s(d)).append('"');
        s(d); d.readByte();
        for (int i = d.readInt(); i > 0; i--) r.append(texto(d));
        return r.toString();
    }
}
