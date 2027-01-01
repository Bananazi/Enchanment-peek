package com.example.enchantpeek;

import io.netty.buffer.ByteBuf;
import net.minecraft.block.BlockEnchantmentTable;
import net.minecraft.client.Minecraft;
import net.minecraft.enchantment.Enchantment;
import net.minecraft.entity.player.EntityPlayer;
import net.minecraft.entity.player.EntityPlayerMP;
import net.minecraft.inventory.ContainerEnchantment;
import net.minecraft.item.ItemStack;
import net.minecraft.util.math.BlockPos;
import net.minecraftforge.client.event.RenderGameOverlayEvent;
import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.common.event.FMLPreInitializationEvent;
import net.minecraftforge.fml.common.eventhandler.SubscribeEvent;
import net.minecraftforge.fml.common.gameevent.TickEvent;
import net.minecraftforge.fml.common.network.NetworkRegistry;
import net.minecraftforge.fml.common.network.simpleimpl.*;
import net.minecraftforge.fml.relauncher.Side;

import java.util.*;

@Mod(modid = "enchantpeek", name = "Enchant Peek", version = "1.0")
public class EnchantPeek {
    static SimpleNetworkWrapper net;
    static volatile int[] latest = new int[0];

    @Mod.EventHandler
    public void preInit(FMLPreInitializationEvent e) {
        net = NetworkRegistry.INSTANCE.newSimpleChannel("enchantpeek");
        net.registerMessage(Handler.class, Msg.class, 0, Side.CLIENT);
    }

    public static class Msg implements IMessage {
        int[] data = new int[0];
        public Msg() {}
        Msg(int[] d) { data = d; }
        @Override public void toBytes(ByteBuf b) {
            b.writeInt(data.length);
            for (int i : data) b.writeInt(i);
        }
        @Override public void fromBytes(ByteBuf b) {
            data = new int[b.readInt()];
            for (int i = 0; i < data.length; i++) data[i] = b.readInt();
        }
    }

    public static class Handler implements IMessageHandler<Msg, IMessage> {
        @Override public IMessage onMessage(Msg m, MessageContext c) {
            latest = m.data;
            return null;
        }
    }

    @Mod.EventBusSubscriber(modid = "enchantpeek")
    public static class Server {
        private static final Map<EntityPlayer, int[]> sent = new WeakHashMap<>();
        private static Method list;

        @SubscribeEvent
        public static void tick(TickEvent.PlayerTickEvent e) {
            if (e.phase != TickEvent.Phase.END || !(e.player instanceof EntityPlayerMP)
                    || e.player.ticksExisted % 10 != 0) return;
            int[] data = compute(e.player);
            if (!Arrays.equals(data, sent.get(e.player))) {
                sent.put(e.player, data);
                net.sendTo(new Msg(data), (EntityPlayerMP) e.player);
            }
        }

        private static BlockPos nearestTable(EntityPlayer p) {
            BlockPos origin = new BlockPos(p), best = null;
            for (BlockPos pos : BlockPos.getAllInBox(origin.add(-6, -3, -6), origin.add(6, 3, 6))) {
                if (p.world.getBlockState(pos).getBlock() instanceof BlockEnchantmentTable
                        && (best == null || pos.distanceSq(origin) < best.distanceSq(origin))) {
                    best = pos;
                }
            }
            return best;
        }

        // Per slot: cost, hint id, hint level
        private static int[] compute(EntityPlayer p) {
            ItemStack held = p.getHeldItemMainhand();
            if (held.isEmpty()) return new int[0];
            BlockPos table = nearestTable(p);
            if (table == null) return new int[0];
            // A hidden, temporary table: the real item is never touched
            ContainerEnchantment c = new ContainerEnchantment(p.inventory, p.world, table);
            ItemStack copy = held.copy();
            copy.setCount(1);
            c.tableInventory.setInventorySlotContents(0, copy);
            int[] out = new int[9];
            for (int slot = 0; slot < 3; slot++) {
                out[slot * 3] = c.enchantLevels[slot];
                out[slot * 3 + 1] = c.enchantClue[slot];
                out[slot * 3 + 2] = c.worldClue[slot];
            }
            return out;
        }
    }

    @Mod.EventBusSubscriber(modid = "enchantpeek", value = Side.CLIENT)
    public static class Overlay {
        @SubscribeEvent
        public static void render(RenderGameOverlayEvent.Post e) {
            if (e.getType() != RenderGameOverlayEvent.ElementType.TEXT) return;
            Minecraft mc = Minecraft.getMinecraft();
            if (mc.currentScreen != null) return;
            int[] d = latest;
            int y = 5;
            for (int i = 0; i + 2 < d.length; i += 3) {
                if (d[i] <= 0) continue;
                Enchantment h = Enchantment.getEnchantmentByID(d[i + 1]);
                String hint = h == null ? "?" : h.getTranslatedName(d[i + 2]);
                mc.fontRenderer.drawStringWithShadow("Slot " + (i / 3 + 1) + " (level " + d[i] + ")", 5, y, 0xFFFF55);
                mc.fontRenderer.drawStringWithShadow("  Hint: " + hint, 5, y + 10, 0x55FFFF);
                y += 20;
            }
        }
    }
}
