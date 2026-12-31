package villagerrng;

import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInboundHandlerAdapter;
import net.minecraft.network.play.server.SPacketConfirmTransaction;
import net.minecraft.network.play.server.SPacketCustomSound;
import net.minecraft.network.play.server.SPacketSoundEffect;
import net.minecraft.network.play.server.SPacketTimeUpdate;
import net.minecraft.util.SoundEvent;

/**
 * Observes server packets on a remote connection and timestamps them on the network
 * thread. It does not change the packets: everything is passed on as received.
 */
public final class TapRed extends ChannelInboundHandlerAdapter {
    @Override
    public void channelRead(ChannelHandlerContext ctx, Object msg) throws Exception {
        long ahora = System.nanoTime();
        try {
            if (msg instanceof SPacketTimeUpdate) {
                RelojRemoto.ancla(((SPacketTimeUpdate) msg).getTotalWorldTime() + 1L, ahora);
            } else if (msg instanceof SPacketConfirmTransaction) {
                Escucha.confirmacion(ahora);
            } else if (msg instanceof SPacketSoundEffect) {
                SPacketSoundEffect p = (SPacketSoundEffect) msg;
                SoundEvent s = p.getSound();
                if (s != null) {
                    Escucha.sonidoRed(s.getSoundName().getPath(), p.getPitch(),
                            p.getX(), p.getY(), p.getZ(), ahora);
                }
            } else if (msg instanceof SPacketCustomSound) {
                SPacketCustomSound p = (SPacketCustomSound) msg;
                String n = p.getSoundName();
                if (n != null) {
                    int k = n.indexOf(':');
                    if (k >= 0) n = n.substring(k + 1);
                    Escucha.sonidoRed(n, p.getPitch(), p.getX(), p.getY(), p.getZ(), ahora);
                }
            }
        } catch (Throwable ignored) {
        }
        super.channelRead(ctx, msg);
    }
}
