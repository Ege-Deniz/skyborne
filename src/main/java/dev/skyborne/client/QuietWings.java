package dev.skyborne.client;

import com.geckolib.constant.dataticket.DataTicket;
import com.geckolib.renderer.base.BoneSnapshots;
import dev.skyborne.entity.DragonSpecies;
import net.minecraft.util.Mth;

/**
 * The wings half folded at the top of a climb: a bit less than half of the way from the gliding pose to the diving one, the
 * same angles tools/gen_dragons.py uses for those two. (An animation can only be the one or the other.)
 */
final class QuietWings {
    static final DataTicket<Float> TUCK = DataTicket.create("skyborne_tuck", Float.class);
    private static final String[] SIDES = {"left_", "right_"};
    private static final float HALF = 0.46F * Mth.DEG_TO_RAD;

    private QuietWings() {}

    static void tuck(BoneSnapshots bones, DragonSpecies species, float how) {
        if (how <= 0F) return;
        // small stiff wings don't fold as far as long ones
        float arm = species == DragonSpecies.LUMENMOTH ? 38F : species == DragonSpecies.DUNESKATE ? 43F : 56F;
        float fore = species == DragonSpecies.LUMENMOTH ? 20F : species == DragonSpecies.DUNESKATE ? 28F : 50F;
        float close = fore / 50F;
        for (String side : SIDES) {
            float to = (side == SIDES[0] ? 1F : -1F) * how * HALF;
            for (int pair = 0; pair < (species == DragonSpecies.LUMENMOTH ? 2 : 1); pair++) {
                String wing = pair == 0 ? side : side + "hind";
                bones.ifPresent(wing + "wing", b -> b.setRotY(b.getRotY() - arm * to).setRotZ(b.getRotZ() + 7F * to));
                bones.ifPresent(wing + "forearm", b -> b.setRotY(b.getRotY() + fore * to));
                for (int i = 1; i <= 5; i++) {
                    float finger = (52F - 8F * i) * close;
                    bones.ifPresent(wing + "finger" + i, b -> b.setRotY(b.getRotY() - finger * to));
                }
            }
        }
    }
}
