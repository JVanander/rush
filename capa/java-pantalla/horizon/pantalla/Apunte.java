package horizon.pantalla;

import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.Style;
import net.minecraft.network.chat.contents.PlainTextContents;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.util.FormattedCharSequence;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;

/** La lista de dibujos de un cuadro, en los bytes que lee Rust (mod/rush/src/pantalla.rs). */
final class Apunte {
    static final int TEXTURA = 1, FIGURA = 2, RECTANGULO = 3, DEGRADADO = 4, TEXTO = 5, ITEM = 6, POSE = 7, SIN_POSE = 8,
            RECORTE = 9, SIN_RECORTE = 10, GLOBO = 11;

    private final ByteArrayOutputStream bytes = new ByteArrayOutputStream(1024);
    private final DataOutputStream d = new DataOutputStream(bytes);

    byte[] listo() { return bytes.toByteArray(); }

    Apunte cosa(int tipo) { try { d.writeByte(tipo); } catch (IOException e) { throw new IllegalStateException(e); } return this; }
    Apunte n(int... v) { try { for (int i : v) d.writeInt(i); } catch (IOException e) { throw new IllegalStateException(e); } return this; }
    Apunte f(float... v) { try { for (float x : v) d.writeFloat(x); } catch (IOException e) { throw new IllegalStateException(e); } return this; }
    Apunte s(String v) { byte[] b = v.getBytes(StandardCharsets.UTF_8); try { d.writeInt(b.length); d.write(b); } catch (IOException e) { throw new IllegalStateException(e); } return this; }

    Apunte bytes(byte[] b) { bytes.writeBytes(b); return this; } // d no guarda nada por su cuenta
    /** Unos trazos con su turno. Si no hay, no se manda nada. */
    Apunte grupo(int turno, Apunte trazos) {
        byte[] b = trazos.listo();
        return b.length == 0 ? this : n(turno, b.length).bytes(b);
    }

    /** Los textos con clave se mandan sin traducir: así salen en el idioma del jugador. */
    Apunte texto(Component c) {
        if (c.getContents() instanceof TranslatableContents t) {
            cosa(1).s(t.getKey()).s(t.getFallback() == null ? "" : t.getFallback()).n(t.getArgs().length);
            for (Object a : t.getArgs()) { if (a instanceof Component x) texto(x); else texto(Component.literal(String.valueOf(a))); }
        } else {
            cosa(0).s(c.getContents() instanceof PlainTextContents p ? p.text() : c.plainCopy().getString());
        }
        estilo(c.getStyle());
        n(c.getSiblings().size());
        for (Component h : c.getSiblings()) texto(h);
        return this;
    }

    /** Un texto que Minecraft ya partió en letras con su estilo: se juntan las que van iguales. */
    static Component juntar(FormattedCharSequence letras) {
        MutableComponent todo = Component.empty();
        StringBuilder trozo = new StringBuilder();
        Style[] estilo = {Style.EMPTY};
        letras.accept((i, s, letra) -> {
            if (!s.equals(estilo[0]) && !trozo.isEmpty()) {
                todo.append(Component.literal(trozo.toString()).setStyle(estilo[0]));
                trozo.setLength(0);
            }
            estilo[0] = s;
            trozo.appendCodePoint(letra);
            return true;
        });
        if (!trozo.isEmpty()) todo.append(Component.literal(trozo.toString()).setStyle(estilo[0]));
        return todo.getSiblings().size() == 1 ? todo.getSiblings().getFirst() : todo;
    }

    private void estilo(Style s) {
        s(s.getColor() == null ? "" : s.getColor().serialize());
        cosa((s.isBold() ? 1 : 0) | (s.isItalic() ? 2 : 0) | (s.isUnderlined() ? 4 : 0) | (s.isStrikethrough() ? 8 : 0) | (s.isObfuscated() ? 16 : 0));
    }
}
