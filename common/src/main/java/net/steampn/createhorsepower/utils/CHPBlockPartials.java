package net.steampn.createhorsepower.utils;

import dev.engine_room.flywheel.lib.model.baked.PartialModel;
import net.steampn.createhorsepower.platform.CHPApi;

public class CHPBlockPartials {
    public static final PartialModel HORSE_CRANK_COG = get("horse_crank/inner");
    public static final PartialModel GIN = get("horse_gin/inner");
    public static final PartialModel DRUM = get("horse_gin/drum");
    public static final PartialModel MAST = get("horse_gin/mast");
    public static final PartialModel CAP = get("horse_gin/cap");
    public static final PartialModel RIM_CLIP = get("horse_gin/rim_clip");
    public static final PartialModel RIM = get("horse_gin/rim");
    public static final PartialModel BAND = get("horse_gin/band");
    public static final PartialModel TIP = get("horse_gin/tip");
    public static final PartialModel BRACE = get("horse_gin/brace");
    public static final PartialModel YOKE = get("horse_gin/yoke");
    public static final PartialModel[] BEAMS = lengths("beam");
    public static final PartialModel[] STRAPS = lengths("strap");

    private static PartialModel[] lengths(String name) {
        PartialModel[] models = new PartialModel[5];
        for (int i = 0; i < models.length; i++) models[i] = get("horse_gin/" + name + "_" + (1 << i));
        return models;
    }

    public static PartialModel HORSE_CRANK_BASE = get("horse_crank/block");

    public static PartialModel get(String path){
        return PartialModel.of(CHPApi.modId("block/" + path));
    }


    public static void load(){}
}
