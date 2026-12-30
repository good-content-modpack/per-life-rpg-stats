package com.goodcontent.perliferpgstats.gametest;

import com.goodcontent.perliferpgstats.RpgStatsMod;
import com.goodcontent.perliferpgstats.common.config.HeartFragmentConfig;
import com.goodcontent.perliferpgstats.common.event.StillBeatingHeartAltarHandler;
import com.goodcontent.perliferpgstats.common.item.HeartFragmentEntitlements;
import com.goodcontent.perliferpgstats.common.item.ModItems;
import com.goodcontent.perliferpgstats.common.item.StillBeatingHeartData;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;
import com.mojang.authlib.GameProfile;
import io.netty.channel.Channel;
import io.netty.channel.ChannelHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelInitializer;
import io.netty.channel.ChannelOutboundHandlerAdapter;
import io.netty.channel.ChannelPromise;
import io.netty.channel.embedded.EmbeddedChannel;
import io.netty.util.ReferenceCountUtil;
import java.io.IOException;
import java.math.BigInteger;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.List;
import java.util.UUID;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.gametest.framework.GameTestServer;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.network.Connection;
import net.minecraft.network.ConnectionProtocol;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.network.protocol.handshake.ClientIntentionPacket;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.storage.LevelResource;
import net.minecraftforge.common.MinecraftForge;
import net.minecraftforge.event.entity.player.PlayerEvent;
import net.minecraftforge.event.entity.EntityJoinLevelEvent;
import net.minecraftforge.event.entity.living.LivingDeathEvent;
import net.minecraftforge.eventbus.api.EventPriority;
import net.minecraftforge.eventbus.api.SubscribeEvent;
import net.minecraftforge.gametest.GameTestHolder;
import net.minecraftforge.gametest.PrefixGameTestTemplate;
import net.minecraftforge.network.ConnectionType;
import net.minecraftforge.network.NetworkHooks;

/** Real server death/PlayerList clone/respawn; synthetic transport is NOT a client/network test. */
@GameTestHolder(RpgStatsMod.MODID)
@PrefixGameTestTemplate(false)
public final class FragmentEntitlementGameTests {
    private FragmentEntitlementGameTests() {}

    private static void requireDisposableWorld(MinecraftServer server) {
        var token = System.getProperty("per_life_rpg_stats.nativeFixtureToken", "");
        try {
            Path directory = Path.of("").toAbsolutePath().normalize();
            Path receipt = directory.resolve(".per-life-rpg-stats-fixture");
            Path world = server.getWorldPath(LevelResource.ROOT).toAbsolutePath().normalize();
            if (!(server instanceof GameTestServer) || !UUID.fromString(token).toString().equals(token)
                    || !directory.endsWith(Path.of("gametest", token)) || !directory.equals(directory.toRealPath())
                    || !directory.resolve("per-life-rpg-stats-test-world").equals(world) || !world.equals(world.toRealPath())
                    || !Files.isRegularFile(receipt, LinkOption.NOFOLLOW_LINKS) || Files.size(receipt) != token.length()
                    || !Files.readString(receipt).equals(token)) {
                throw new IllegalStateException("Entitlement GameTest requires the repo's fresh native fixture");
            }
        } catch (IOException | IllegalArgumentException unavailable) {
            throw new IllegalStateException("Cannot verify disposable entitlement GameTest world", unavailable);
        }
    }

    @GameTest(template = "empty", timeoutTicks = 80)
    public static void serverDeathCloneRetainsFullInventoryEntitlement(GameTestHelper helper) {
        MinecraftServer server = helper.getLevel().getServer();
        requireDisposableWorld(server);
        helper.assertTrue(StillBeatingHeartAltarHandler.INSTANCE.isBloodMagicLoaded(),
                "Blood Magic provider absent: a gated-off death is not entitlement coverage");
        // Independent expected value: for peak 30, floor(4 * (2^(30/10) - 1)) = 28.
        // Refuse another server config rather than reuse the production calculation as an oracle.
        helper.assertTrue(HeartFragmentConfig.INSTANCE.entitlementScale() == 4,
                "Fixture requires the reviewed default heart entitlement scale 4");
        UUID id = UUID.randomUUID();
        GameProfile profile = new GameProfile(id, "HeartDeathTest");
        Path data = server.getWorldPath(LevelResource.PLAYER_DATA_DIR).resolve(id + ".dat");
        Path old = data.resolveSibling(data.getFileName() + "_old");
        Path stats = server.getWorldPath(LevelResource.PLAYER_STATS_DIR).resolve(id + ".json");
        Path advances = server.getWorldPath(LevelResource.PLAYER_ADVANCEMENTS_DIR).resolve(id + ".json");
        for (Path path : List.of(data, old, stats, advances)) {
            helper.assertTrue(!Files.exists(path, LinkOption.NOFOLLOW_LINKS),
                    "Refusing a synthetic actor UUID with pre-existing saved state: " + path);
        }
        var fragment = ForgeRegistries.ITEMS.getValue(ResourceLocation.fromNamespaceAndPath(
                RpgStatsMod.MODID, "heart_fragment"));
        helper.assertTrue(fragment != null, "Installed heart fragment registry item missing");
        Connection connection = new Connection(PacketFlow.SERVERBOUND);
        EmbeddedChannel channel = new EmbeddedChannel(new ChannelInitializer<Channel>() {
            @Override protected void initChannel(Channel ch) {
                ch.pipeline().addLast("death_test_sink", new ChannelOutboundHandlerAdapter() {
                    @Override public void write(ChannelHandlerContext ctx, Object packet, ChannelPromise promise) {
                        ReferenceCountUtil.release(packet);
                        promise.setSuccess();
                    }
                });
                ch.pipeline().addLast("packet_handler", (ChannelHandler) connection);
            }
        });
        ServerPlayer original = new ServerPlayer(server, helper.getLevel(), profile);
        FullInventoryOnClone fill = new FullInventoryOnClone(id, original, fragment);
        ItemEntity existing = new ItemEntity(helper.getLevel(), 0, 0, 0, new ItemStack(fragment));
        try {
            helper.assertTrue(connection.channel() == channel && channel.isActive(),
                    "Synthetic transport not attached to the normal ServerPlayer");
            NetworkHooks.registerServerLoginChannel(connection,
                    new ClientIntentionPacket("localhost", 0, ConnectionProtocol.LOGIN));
            helper.assertTrue(NetworkHooks.getConnectionType(() -> connection) == ConnectionType.MODDED,
                    "Forge modded connection metadata missing");
            connection.setProtocol(ConnectionProtocol.PLAY);
            channel.runPendingTasks();
            channel.checkException();
            server.getPlayerList().placeNewPlayer(connection, original);
            server.getConnection().getConnections().add(connection);
            original.setGameMode(GameType.SURVIVAL);
            BlockPos site = helper.absolutePos(new BlockPos(2, 2, 2));
            original.teleportTo(helper.getLevel(), site.getX() + .5, site.getY(), site.getZ() + .5, 0, 0);
            existing.setPos(original.position());
            existing.setNeverPickUp();
            helper.assertTrue(helper.getLevel().addFreshEntity(existing), "Could not install the fixture-owned preexisting item");
            helper.assertTrue(server.getPlayerList().getPlayer(id) == original,
                    "PlayerList did not register the ordinary server player");
            original.experienceLevel = 10;
            original.setHealth(1.0F);
            helper.assertTrue(HeartFragmentEntitlements.INSTANCE.nextPending(original.getPersistentData()) == null,
                    "New actor already carried a heart entitlement");
            // New ServerPlayer has 60 ticks of spawn protection. Void damage is a genuine
            // native BYPASSES_INVULNERABILITY death mechanism, NOT ordinary combat coverage.
            var fatal = helper.getLevel().damageSources().fellOutOfWorld();
            helper.assertTrue(fatal.is(DamageTypeTags.BYPASSES_INVULNERABILITY),
                    "Fixture cannot bypass native spawn protection without mutating its timer");
            var cancellation = new LateDeathCancellation(original);
            MinecraftForge.EVENT_BUS.register(cancellation);
            try { original.hurt(fatal, 2.0F); }
            finally { MinecraftForge.EVENT_BUS.unregister(cancellation); }
            helper.assertTrue(cancellation.observed, "Fixture did not cancel a genuine death event at LOWEST");
            original.setHealth(1.0F);
            // The player survived, earned a higher peak, then spent down to 10 before final death.
            original.experienceLevel = 30;
            original.doTick();
            helper.assertTrue(HeartFragmentEntitlements.INSTANCE.nextPending(original.getPersistentData()) == null
                            && original.getInventory().countItem(fragment) == 0,
                    "A surviving actor must not receive a reward for an event cancelled by a later listener");
            original.invulnerableTime = 0;
            original.experienceLevel = 10;
            MinecraftForge.EVENT_BUS.register(fill);
            helper.assertTrue(original.hurt(fatal, 2.0F) && original.isDeadOrDying(),
                    "Actual bypass-invulnerability fatal server damage did not reach final death");
            var before = HeartFragmentEntitlements.INSTANCE.pending(original.getPersistentData());
            helper.assertTrue(before.size() == 1 && BigInteger.valueOf(28).equals(before.get(0).getFragments()),
                    "Final death must pay peak 30, not held level 10 or the cancelled death");
            UUID entitlement = before.get(0).getId();
            // The connection keeps ticking the original player on the death screen.
            for (int i = 0; i < 3; i++) original.doTick();
            helper.assertTrue(original.getInventory().countItem(fragment) == 0
                            && before.equals(HeartFragmentEntitlements.INSTANCE.pending(original.getPersistentData())),
                    "Death-screen ticks must leave the exact reward pending, not pay the discarded inventory");
            // This observer fills the NEW actor during the actual Forge Clone event. It never
            // posts a synthetic Clone/Respawn/Death event or calls the production handler.
            ServerPlayer replacement = server.getPlayerList().respawn(original, false);
            fill.actor = replacement;
            helper.assertTrue(fill.observed && replacement != original
                            && server.getPlayerList().getPlayer(id) == replacement,
                    "PlayerList did not run the native death clone and respawn lifecycle");
            helper.assertTrue(replacement.getInventory().items.stream().allMatch(stack ->
                            stack.is(Items.COBBLESTONE) && stack.getCount() == 64),
                    "Clone observer did not establish a full main inventory before respawn delivery");
            helper.assertTrue(replacement.getInventory().countItem(fragment) == 0 && fill.fragmentDrops == 0,
                    "Full inventory must neither insert nor spawn a fragment payout");
            replacement.doTick(); // Full inventory: retry without consuming the reward.
            var pending = HeartFragmentEntitlements.INSTANCE.pending(replacement.getPersistentData());
            helper.assertTrue(pending.size() == 1 && pending.get(0).getId().equals(entitlement)
                            && BigInteger.valueOf(28).equals(pending.get(0).getFragments()),
                    "Clone and full-inventory respawn must retain the one exact pending entitlement");
            replacement.setGameMode(GameType.CREATIVE);
            helper.assertTrue(replacement.getAbilities().instabuild, "Fixture did not establish creative insertion behavior");
            replacement.doTick();
            helper.assertTrue(pending.equals(HeartFragmentEntitlements.INSTANCE.pending(replacement.getPersistentData()))
                            && replacement.getInventory().countItem(fragment) == 0,
                    "Creative full inventory must not consume the exact survival entitlement");
            replacement.getInventory().setItem(0, ItemStack.EMPTY);
            replacement.doTick();
            helper.assertTrue(pending.equals(HeartFragmentEntitlements.INSTANCE.pending(replacement.getPersistentData()))
                            && replacement.getInventory().countItem(fragment) == 0,
                    "Creative inventory with space must defer the same entitlement until survival");
            var legacy = StillBeatingHeartData.createForLevel(10, ModItems.INSTANCE.getSTILL_BEATING_HEART().get());
            replacement.setItemInHand(InteractionHand.MAIN_HAND, legacy);
            for (int i = 0; i < 2; i++) legacy.getItem().use(replacement.serverLevel(), replacement, InteractionHand.MAIN_HAND);
            helper.assertTrue(legacy.getCount() == 1 && pending.equals(HeartFragmentEntitlements.INSTANCE.pending(replacement.getPersistentData())),
                    "Creative reuse of a legacy heart must not generate an entitlement");
            replacement.setGameMode(GameType.SURVIVAL);
            replacement.getInventory().setItem(0, ItemStack.EMPTY);
            // Manual doTick bypasses the world tick that advances Entity.tickCount.
            // Allow one bounded no-capacity retry window and then another for duplication.
            for (int tick = 0; tick < 20; tick++) {
                replacement.tickCount++;
                replacement.doTick();
            }
            helper.assertTrue(replacement.getInventory().countItem(fragment) == 28,
                    "Survival payout must arrive within the 20-tick retry window");
            replacement.tickCount += 20;
            replacement.doTick(); // A later retry must not duplicate the payout.
            helper.assertTrue(replacement.getInventory().countItem(fragment) == 28
                            && HeartFragmentEntitlements.INSTANCE.pending(replacement.getPersistentData()).isEmpty(),
                    "The living replacement must receive exactly 28 fragments once space opens");
            helper.assertTrue(fill.fragmentDrops == 0 && existing.isAlive(),
                    "Fixture observation must neither drop a payout nor erase a preexisting nearby fragment");
            helper.succeed();
        } finally {
            MinecraftForge.EVENT_BUS.unregister(fill);
            try {
                // Observation never proves ownership. Clean up only the item we created.
                if (existing.isAlive()) existing.discard();
                ServerPlayer current = server.getPlayerList().getPlayer(id);
                if (current != null) server.getPlayerList().remove(current);
            } finally {
                server.getConnection().getConnections().remove(connection);
                channel.finishAndReleaseAll();
                for (Path path : List.of(data, old, stats, advances)) {
                    try {
                        if (Files.isSymbolicLink(path)) throw new IOException("Synthetic state path replaced by symlink: " + path);
                        Files.deleteIfExists(path);
                    } catch (IOException cleanup) {
                        throw new IllegalStateException("Could not remove synthetic playerdata: " + path, cleanup);
                    }
                }
            }
        }
    }

    private static final class LateDeathCancellation {
        private final ServerPlayer actor;
        private boolean observed;
        private LateDeathCancellation(ServerPlayer actor) { this.actor = actor; }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void cancel(LivingDeathEvent event) {
            if (event.getEntity() != actor) return;
            observed = true;
            event.setCanceled(true);
        }
    }

    private static final class FullInventoryOnClone {
        private final UUID originalId;
        private ServerPlayer actor;
        private final Item fragment;
        private int fragmentDrops;
        private boolean observed;
        private FullInventoryOnClone(UUID originalId, ServerPlayer actor, Item fragment) {
            this.originalId = originalId; this.actor = actor; this.fragment = fragment;
        }

        @SubscribeEvent
        public void observeNativeSpawn(EntityJoinLevelEvent event) {
            if (event.loadedFromDisk() || event.getLevel() != actor.level()
                    || event.getEntity().distanceToSqr(actor) > 9.0D) return;
            if (event.getEntity() instanceof ItemEntity item && item.getItem().is(fragment)) {
                fragmentDrops += item.getItem().getCount();
            }
        }

        @SubscribeEvent(priority = EventPriority.LOWEST)
        public void fillDuringActualClone(PlayerEvent.Clone event) {
            if (!event.isWasDeath() || !event.getOriginal().getUUID().equals(originalId)) return;
            for (int slot = 0; slot < event.getEntity().getInventory().items.size(); slot++) {
                event.getEntity().getInventory().items.set(slot, new ItemStack(Items.COBBLESTONE, 64));
            }
            observed = true;
        }
    }
}
