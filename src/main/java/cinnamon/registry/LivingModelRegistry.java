package cinnamon.registry;

import cinnamon.utils.Resource;

public enum LivingModelRegistry {
    //food
    PICKLE(1.5f, "pickle.obj"),
    STRAWBERRY(0.625f, "strawberry.obj"),
    TOMATO(0.75f, "tomato.obj"),
    CHERRY(0.625f, "cherry.obj"),
    ICE_CREAM_SANDWICH(1.375f, "ice_cream_sandwich.obj"),
    DONUT(1.875f, "donut.obj"),
    ICE_CREAM(0.75f, "ice_cream.obj"),
    PANCAKE(1.125f, "pancake.obj"),
    COXINHA(0.75f, "coxinha.obj"),

    //other
    DUMMY(2f, "dummy.obj"),
    TARGET(1.72f, "target.bbmodel");

    public static final LivingModelRegistry[] FOOD_MODELS = new LivingModelRegistry[]{
            PICKLE, STRAWBERRY, TOMATO, CHERRY, ICE_CREAM_SANDWICH, DONUT, ICE_CREAM, PANCAKE, COXINHA
    };

    private static final String MODELS_PATH = "models/entities/living/";

    public final Resource resource;
    public final float eyeHeight;

    LivingModelRegistry(float eyeHeight, String path) {
        String name = name().toLowerCase();
        this.resource = new Resource(MODELS_PATH + name + "/" + path);
        this.eyeHeight = eyeHeight;
    }
}
