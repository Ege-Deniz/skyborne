package dev.skyborne.client;

import java.io.IOException;
import java.io.InputStream;
import java.util.HashSet;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import org.jspecify.annotations.Nullable;

import com.mojang.blaze3d.platform.NativeImage;

import dev.skyborne.Skyborne;
import dev.skyborne.entity.Coat;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.Mth;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.neoforge.client.event.AddClientReloadListenersEvent;

/**
 * A coat with somebody's own markings painted into it. That happens once, the first time a dragon like that is seen, and after that
 * it's a skin like any other: one with stripes and socks takes no longer to draw than a plain one.
 */
@EventBusSubscriber(modid = Skyborne.MODID, value = Dist.CLIENT)
public final class Hide {
    /** More than you'll ever see in one place. The one nobody has looked at for longest goes first. */
    private static final int KEEP = 96;
    private static final Map<Integer, Identifier> MADE = new LinkedHashMap<>(64, 0.75F, true);
    /** What a resource pack has made impossible. Those go plain. */
    private static final Set<Integer> HOPELESS = new HashSet<>();

    private Hide() {}

    /** The skin for this one, or null if it's plain and the coat will do. */
    static @Nullable Identifier of(DragonSpecies species, int genes) {
        int marks = Coat.markings(genes);
        if (marks == 0) return null;
        int coat = Coat.visible(genes), key = (marks * Coat.COUNT + coat) * DragonSpecies.values().length + species.ordinal();
        Identifier made = MADE.get(key);
        if (made != null) return made;
        if (HOPELESS.contains(key)) return null;
        try {
            made = paint(species, coat, genes, key);
        } catch (IOException | RuntimeException e) {
            Skyborne.LOGGER.warn("Couldn't paint the markings of a {}", species.id, e);
            HOPELESS.add(key);
            return null;
        }
        MADE.put(key, made);
        if (MADE.size() > KEEP) {
            Iterator<Identifier> oldest = MADE.values().iterator();
            Minecraft.getInstance().getTextureManager().release(oldest.next());
            oldest.remove();
        }
        return made;
    }

    private static NativeImage read(String name) throws IOException {
        try (InputStream in = Minecraft.getInstance().getResourceManager().open(Identifier.fromNamespaceAndPath(Skyborne.MODID, "textures/entity/" + name + ".png"))) {
            return NativeImage.read(in);
        }
    }

    private static Identifier paint(DragonSpecies species, int coat, int genes, int key) throws IOException {
        String name = "dragon_" + species.id;
        NativeImage skin = read(name + Coat.textureSuffix(species, coat));
        try {
            int one = Coat.marking(genes, 0), other = Coat.marking(genes, 1);
            if (one != 0) lay(skin, name, coat, species, one);
            if (other != 0 && (one == 0 || Coat.kind(one) != Coat.kind(other))) lay(skin, name, coat, species, other);
        } catch (IOException | RuntimeException e) {
            skin.close();
            throw e;
        }
        Identifier id = Identifier.fromNamespaceAndPath(Skyborne.MODID, "hide/" + key);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> "skyborne hide " + key, skin));
        return id;
    }

    private static void lay(NativeImage skin, String name, int coat, DragonSpecies species, int marking) throws IOException {
        int kind = Coat.kind(marking), shift = 16 - 8 * (kind % 3);
        try (NativeImage mask = read(name + "_marks" + kind / 3); NativeImage glow = read(name + Coat.textureSuffix(species, coat) + "_glowmask")) {
            int w = skin.getWidth(), h = skin.getHeight();
            if (mask.getWidth() != w || mask.getHeight() != h || glow.getWidth() != w || glow.getHeight() != h) throw new IOException("the skins aren't the same size");
            // what's under it, and what shines on it
            double r = 0, g = 0, b = 0, n = 0, gr = 0, gg = 0, gb = 0, gn = 0;
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int c = skin.getPixel(x, y), light = glow.getPixel(x, y);
                    if ((mask.getPixel(x, y) >> shift & 0xFF) > 100 && c >>> 24 > 128 && light >>> 24 == 0) {
                        r += c >> 16 & 0xFF;
                        g += c >> 8 & 0xFF;
                        b += c & 0xFF;
                        n++;
                    }
                    if (light >>> 24 > 128) {
                        gr += light >> 16 & 0xFF;
                        gg += light >> 8 & 0xFF;
                        gb += light & 0xFF;
                        gn++;
                    }
                }
            }
            if (n == 0) return;
            float[] under = {(float) (r / n), (float) (g / n), (float) (b / n)};
            float[] shine = gn == 0 ? under : new float[] {(float) (gr / gn), (float) (gg / gn), (float) (gb / gn)};
            float[] paint = colour(under, shine, Coat.shade(marking));
            float level = Math.max(12F, bright(under));
            for (int y = 0; y < h; y++) {
                for (int x = 0; x < w; x++) {
                    int much = mask.getPixel(x, y) >> shift & 0xFF, c = skin.getPixel(x, y);
                    if (much == 0 || c >>> 24 == 0 || glow.getPixel(x, y) >>> 24 != 0) continue;
                    float cr = c >> 16 & 0xFF, cg = c >> 8 & 0xFF, cb = c & 0xFF;
                    // whatever was light or dark there before still is
                    float k = Mth.clamp((cr * 0.3F + cg * 0.59F + cb * 0.11F) / level, 0.72F, 1.22F), t = much / 255F * 0.94F;
                    skin.setPixel(x, y, c & 0xFF000000 | mix(cr, paint[0] * k, t) << 16 | mix(cg, paint[1] * k, t) << 8 | mix(cb, paint[2] * k, t));
                }
            }
        }
    }

    private static float bright(float[] c) {
        return c[0] * 0.3F + c[1] * 0.59F + c[2] * 0.11F;
    }

    private static int mix(float a, float b, float t) {
        return Mth.clamp(Math.round(a + (b - a) * t), 0, 255);
    }

    private static float[] mix(float[] a, float t, float r, float g, float b) {
        return new float[] {a[0] + (r - a[0]) * t, a[1] + (g - a[1]) * t, a[2] + (b - a[2]) * t};
    }

    /** Pale on a white dragon would be nothing at all, and so would dark on a black one. Then it goes the other way, a little. */
    private static float[] colour(float[] under, float[] shine, int shade) {
        float level = bright(under);
        return switch (shade) {
            case 0 -> level > 185 ? mix(under, 0.5F, 150, 132, 124) : mix(under, 0.8F, 246, 239, 224);
            case 1 -> level < 58 ? mix(under, 0.45F, 134, 138, 156) : mix(new float[] {under[0] * 0.3F, under[1] * 0.3F, under[2] * 0.3F}, 0.4F, 24, 21, 30);
            case 2 -> level < 58 ? mix(under, 0.8F, 150, 78, 46) : mix(under, 0.85F, 176, 92, 52);
            default -> mix(shine, 0.12F, under[0], under[1], under[2]);
        };
    }

    /** New pictures: forget everything that was painted on the old ones. */
    @SubscribeEvent
    static void onReload(AddClientReloadListenersEvent event) {
        event.addListener(Identifier.fromNamespaceAndPath(Skyborne.MODID, "hide"), (ResourceManagerReloadListener) (ResourceManager manager) -> {
            for (Identifier id : MADE.values()) Minecraft.getInstance().getTextureManager().release(id);
            MADE.clear();
            HOPELESS.clear();
        });
    }
}
