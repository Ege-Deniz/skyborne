package dev.skyborne.aerie;

import dev.skyborne.block.FeedingTroughBlock;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.levelgen.Heightmap;

/**
 * How good a dragon's home is. A roost looks at what you built around it and scores seven things dragons care about.
 * The total picks a tier, and the tier makes the dragon better: more stamina, faster recovery, stronger wingbeats,
 * and at the top tiers it brings you gifts.
 *
 * <pre>
 *  SPACE    room to stretch: open air around and above the roost          20
 *  LAUNCH   open sky to take off into                                     15
 *  WARMTH   campfires, magma, lava, fire nearby                           15
 *  BEDDING  hay, wool and moss to sleep on                                15
 *  HOARD    gold, emerald, diamond, netherite blocks nearby               25
 *  HEIGHT   dragons like to sleep high up                                 10
 *  PANTRY   a stocked feeding trough close by                             10
 * </pre>
 */
public record AerieScore(int space, int launch, int warmth, int bedding, int hoard, int height, int pantry) {
    public static final AerieScore NONE = new AerieScore(0, 0, 0, 0, 0, 0, 0);
    public static final String[] TIER_NAMES = {"Burrow", "Nest", "Roost", "Aerie", "Sky Citadel"};
    public static final int[] MAX = {20, 15, 15, 15, 25, 10, 10};
    public static final String[] PART_NAMES = {"Space", "Launch", "Warmth", "Bedding", "Hoard", "Height", "Pantry"};
    public static final String[] HINTS = {
            "clear a bigger chamber around the roost",
            "open the sky above it, or a wide window to launch from",
            "add campfires, magma or a lava moat nearby",
            "lay hay bales, wool or moss around it",
            "pile gold, emerald or diamond blocks nearby. Dragons hoard",
            "build higher up. Dragons love altitude",
            "place a Feeding Trough nearby and keep it stocked",
    };

    public int total() {
        int sum = this.space + this.launch + this.warmth + this.bedding + this.hoard + this.height + this.pantry;
        return Math.round(sum * 100F / 110F);
    }

    public int tier() {
        int t = this.total();
        return t >= 80 ? 4 : t >= 60 ? 3 : t >= 40 ? 2 : t >= 20 ? 1 : 0;
    }

    public int[] parts() {
        return new int[] {this.space, this.launch, this.warmth, this.bedding, this.hoard, this.height, this.pantry};
    }

    // ------------------------------------------------------------------ scanning

    public static AerieScore scan(Level level, BlockPos roost) {
        int warmth = 0, bedding = 0, hoard = 0, airAround = 0, cells = 0, pantry = 0;
        BlockPos.MutableBlockPos m = new BlockPos.MutableBlockPos();
        int r = 8;
        for (int dx = -r; dx <= r; dx++) {
            for (int dy = -3; dy <= 8; dy++) {
                for (int dz = -r; dz <= r; dz++) {
                    m.set(roost.getX() + dx, roost.getY() + dy, roost.getZ() + dz);
                    BlockState s = level.getBlockState(m);
                    int dist2 = dx * dx + dz * dz;
                    if (dist2 <= 36 && dy >= 0 && dy <= 5) {
                        cells++;
                        if (s.isAir()) airAround++;
                    }
                    if (s.isAir()) continue;
                    warmth += warmthOf(s);
                    if (dist2 <= 25 && dy <= 3) bedding += beddingOf(s);
                    hoard += hoardOf(s);
                    if (dist2 <= 100 && s.getBlock() instanceof FeedingTroughBlock) {
                        int food = s.getValue(FeedingTroughBlock.FOOD);
                        pantry = Math.max(pantry, food >= 4 ? 10 : food > 0 ? 6 : 2);
                    }
                }
            }
        }
        int space = Math.round(20F * Mth.clamp((airAround / (float) Math.max(1, cells) - 0.35F) / 0.55F, 0F, 1F));

        // launch: open sky straight up, plus clear flight lines out of the roost in the four directions
        int launch = 0;
        int topY = level.getHeight(Heightmap.Types.MOTION_BLOCKING, roost.getX(), roost.getZ());
        if (topY <= roost.getY() + 1) launch += 7;
        BlockPos eye = roost.above(2);
        for (int[] dir : new int[][] {{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            boolean clear = true;
            for (int i = 1; i <= 12 && clear; i++) {
                if (!level.getBlockState(eye.offset(dir[0] * i, 0, dir[1] * i)).isAir()) clear = false;
            }
            if (clear) launch += 2;
        }

        int height = Mth.clamp((roost.getY() - 64) / 12, 0, 10);
        return new AerieScore(space, Math.min(launch, 15), Math.min(warmth, 15), Math.min(bedding, 15), Math.min(hoard, 25), height, pantry);
    }

    private static int warmthOf(BlockState s) {
        Block b = s.getBlock();
        if (b instanceof CampfireBlock) return s.getValue(BlockStateProperties.LIT) ? 4 : 0;
        if (b == Blocks.LAVA) return 3;
        if (b == Blocks.MAGMA_BLOCK) return 2;
        if (s.is(BlockTags.FIRE)) return 2;
        if ((b == Blocks.FURNACE || b == Blocks.BLAST_FURNACE || b == Blocks.SMOKER) && s.getValue(BlockStateProperties.LIT)) return 1;
        return 0;
    }

    private static int beddingOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.HAY_BLOCK) return 2;
        if (s.is(BlockTags.WOOL) || s.is(BlockTags.WOOL_CARPETS)) return 1;
        if (b == Blocks.MOSS_BLOCK || b == Blocks.MOSS_CARPET || b == Blocks.DRIED_KELP_BLOCK) return 1;
        return 0;
    }

    private static int hoardOf(BlockState s) {
        Block b = s.getBlock();
        if (b == Blocks.NETHERITE_BLOCK) return 10;
        if (b == Blocks.DIAMOND_BLOCK) return 6;
        if (b == Blocks.EMERALD_BLOCK) return 4;
        if (b == dev.skyborne.registry.ModBlocks.STAR_LANTERN.get()) return 4; // it is, after all, a star
        if (b == Blocks.GOLD_BLOCK) return 3;
        if (b == Blocks.RAW_GOLD_BLOCK || b == Blocks.AMETHYST_BLOCK || b == Blocks.LAPIS_BLOCK) return 1;
        return 0;
    }

    // ------------------------------------------------------------------ report

    public MutableComponent tierName() {
        int t = this.tier();
        ChatFormatting colour = switch (t) {
            case 4 -> ChatFormatting.LIGHT_PURPLE;
            case 3 -> ChatFormatting.GOLD;
            case 2 -> ChatFormatting.AQUA;
            case 1 -> ChatFormatting.GREEN;
            default -> ChatFormatting.GRAY;
        };
        return Component.literal(TIER_NAMES[t].toUpperCase()).withStyle(colour, ChatFormatting.BOLD);
    }

    /** Lines for chat: a header, one bar per category, then a tip for the weakest one. */
    public Component[] report(Component dragonName) {
        int[] p = this.parts();
        Component[] lines = new Component[p.length + 3];
        lines[0] = Component.literal("[ AERIE ] ").withStyle(ChatFormatting.DARK_GRAY)
                .append(this.tierName())
                .append(Component.literal("  " + this.total() + "/100").withStyle(ChatFormatting.WHITE))
                .append(dragonName == null ? Component.literal("  · unclaimed").withStyle(ChatFormatting.GRAY)
                        : Component.literal("  · home of ").withStyle(ChatFormatting.GRAY).append(dragonName.copy().withStyle(ChatFormatting.WHITE)));
        int weakest = 0;
        float weakestRatio = 2;
        for (int i = 0; i < p.length; i++) {
            float ratio = p[i] / (float) MAX[i];
            if (ratio < weakestRatio) {
                weakestRatio = ratio;
                weakest = i;
            }
            int filled = Math.round(ratio * 10);
            lines[i + 1] = Component.literal(String.format("  %-8s ", PART_NAMES[i].toUpperCase())).withStyle(ChatFormatting.GRAY)
                    .append(Component.literal("■".repeat(filled)).withStyle(ratio >= 0.99F ? ChatFormatting.GOLD : ChatFormatting.AQUA))
                    .append(Component.literal("■".repeat(10 - filled)).withStyle(ChatFormatting.DARK_GRAY))
                    .append(Component.literal("  " + p[i] + "/" + MAX[i]).withStyle(ChatFormatting.DARK_GRAY));
        }
        lines[p.length + 1] = Component.literal("  Next: " + HINTS[weakest] + ".").withStyle(ChatFormatting.YELLOW);
        lines[p.length + 2] = Component.literal("  Perks: ").withStyle(ChatFormatting.GRAY).append(perks(this.tier()));
        return lines;
    }

    public static Component perks(int tier) {
        String s = switch (tier) {
            case 0 -> "+0% stamina";
            case 1 -> "+12% stamina, faster recovery";
            case 2 -> "+24% stamina, stronger wingbeats";
            case 3 -> "+36% stamina, gifts at dawn";
            default -> "+48% stamina, rare treasure at dawn";
        };
        return Component.literal(s).withStyle(ChatFormatting.WHITE);
    }
}
