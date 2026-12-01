package dev.stsv.core.pack;

import org.bukkit.configuration.ConfigurationSection;

import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 렌더 예산: how many faces a shipped 3D model may have, as the pack sends it (after {@link FaceReducer}). Every face is a
 * quad the client draws again every frame for every placed copy, so these keep a big base light. A test
 * (RenderBudgetTest) fails when a model goes over, naming the model, its faces and its budget.
 *
 * <p>To change a budget, change the number here (docs/ART_STYLE.md, 렌더 예산, explains how they were chosen). A model that
 * really needs more gets a line in {@link #EXCEPTIONS} with the reason, instead of a higher budget for its whole kind.
 */
public final class RenderBudget {

    /** Kinds of 3D model and their face budgets. */
    public enum Category {
        FURNITURE_SMALL("1칸 가구·소품", 300),
        FURNITURE_LARGE("여러 칸 가구", 440),
        MACHINE_0("직업 기계 기본", 400),
        MACHINE_1("직업 기계 1강", 460),
        MACHINE_2("직업 기계 2강", 640),
        MACHINE_3("직업 기계 3강", 720),
        MACHINE_4("직업 기계 4강 (4세대)", 800),
        MACHINE_PART("기계 회전 부품", 160),
        COSMETIC("치장 (머리·등·꼬리…)", 300),
        PET("펫", 200),
        // 후원 치장 (cosmetic.exclusive: donation): a few players wear a whole set at once, and the set is what they paid
        // for, so a looser budget than the gacha's (rounder balls, smooth tails, painted planets). docs/ART_STYLE.md
        DONATION("후원 치장 (모델 · 부품 · 각성 · 발자국 · 처치)", 1200),
        DONATION_PET("후원 펫", 500),
        VEHICLE("탈것 몸체", 600),
        VEHICLE_WHEEL("탈것 바퀴", 80),
        VEHICLE_PART("탈것 부품 (경광등·짐·페달)", 240),
        VEHICLE_TRAILER("탈것 트레일러 몸체 (하나)", 400),
        VEHICLE_ANIMAL("탈것 끄는 동물의 다리·머리 (하나)", 160),
        VEHICLE_TOOL("탈것 작업기 (쟁기·로터리·파종기·수확기·그물·덮개, 하나)", 480),
        CARRIER("등에 지는 것 (지게, 짐 단계 하나)", 300),
        OTHER("그 밖의 3D 모델", 300);

        public final String label;
        public final int faces;

        Category(String label, int faces) {
            this.label = label;
            this.faces = faces;
        }
    }

    /** Models allowed more than their kind's budget: model ("ns:name") -> {faces, why}. Empty is the goal. */
    public static final Map<String, Object[]> EXCEPTIONS = Map.ofEntries(
            // 특별 탈것 로데오 황소: the bull is the vehicle's real body (shown as its moving part; the stand under it, the
            // "body", is a plain mat): a vehicle body's budget, not a part's
            Map.entry("stsv:rodeo_bull_bull", new Object[]{Category.VEHICLE.faces, "로데오 황소의 황소 (움직이는 부품이지만 실제 몸체: 탈것 몸체 예산)"}),
            // 쇼케이스 팬텀 GT: 서버에 한 대뿐인 최고 디테일 차 (1블록 32픽셀, 곡면을 1픽셀 칸으로 깎음: 예산 없이)
            Map.entry("stsv:phantom_gt", new Object[]{40000, "쇼케이스 팬텀 GT 몸체 (예산 없음)"}),
            Map.entry("stsv:phantom_gt_door_l", new Object[]{4000, "쇼케이스 팬텀 GT 문 (예산 없음)"}),
            Map.entry("stsv:phantom_gt_door_r", new Object[]{4000, "쇼케이스 팬텀 GT 문 (예산 없음)"}),
            Map.entry("stsv:wheel_phantom", new Object[]{2000, "쇼케이스 팬텀 GT 바퀴 (예산 없음)"}),
            // 후원 차 6종: 1블록 16픽셀에 기울인 판 + 텍스처로 디테일을 올림 (차체 1600 · 바퀴 130까지, 문은 부품 예산 안)
            Map.entry("stsv:muscle_car", new Object[]{1600, "후원 머슬카 몸체"}),
            Map.entry("stsv:wheel_muscle", new Object[]{130, "후원 머슬카 바퀴"}),
            Map.entry("stsv:concept_ev", new Object[]{1600, "후원 콘셉트 EV 몸체"}),
            Map.entry("stsv:wheel_concept", new Object[]{130, "후원 콘셉트 EV 바퀴"}),
            Map.entry("stsv:retro_camper", new Object[]{1600, "후원 캠핑밴 몸체"}),
            Map.entry("stsv:wheel_retro_camper", new Object[]{130, "후원 캠핑밴 바퀴"}),
            Map.entry("stsv:classic_roadster", new Object[]{1600, "후원 클래식 로드스터 몸체"}),
            Map.entry("stsv:wheel_classic", new Object[]{130, "후원 클래식 로드스터 바퀴"}),
            Map.entry("stsv:sidecar_bike", new Object[]{1600, "후원 사이드카 몸체"}),
            Map.entry("stsv:wheel_sidecar", new Object[]{130, "후원 사이드카 바퀴"}),
            Map.entry("stsv:sushi_carnival", new Object[]{1600, "후원 초밥 카니발 몸체"}),
            Map.entry("stsv:wheel_sushi_carnival", new Object[]{130, "후원 초밥 카니발 바퀴"}),
            // 비밀 임무 보상 검은 세단 · 요원 K: 후원 차와 같은 방식 (16px, 기울인 판 + 텍스처), 서버에 몇 대 없는 차
            Map.entry("stsv:agent_sedan", new Object[]{1600, "비밀 임무 보상 검은 세단 몸체"}),
            Map.entry("stsv:wheel_agent_sedan", new Object[]{130, "비밀 임무 보상 검은 세단 바퀴"}),
            // 숨은 비밀 '폐차고의 주인' 의 차 미완의 질주: 같은 방식 (16px, 기울인 판 + 텍스처), 실내 (롤케이지 · 버킷 시트) 가 보이는 차, 서버에 몇 대 없음
            Map.entry("stsv:racer_coupe", new Object[]{1600, "숨은 비밀 보상 미완의 질주 몸체"}),
            Map.entry("stsv:wheel_racer", new Object[]{130, "숨은 비밀 보상 미완의 질주 바퀴"}),
            Map.entry("stsv:dragon_sword", new Object[]{450, "후원 도구 스킨 청룡언월도 (손에 하나만 드는 도구)"}),
            Map.entry("stsv:magma_sword", new Object[]{450, "후원 도구 스킨 화산 대검 (손에 하나만 드는 도구)"}),
            Map.entry("stsv:frost_sword", new Object[]{450, "후원 도구 스킨 고드름 대검 (손에 하나만 드는 도구)"}),
            Map.entry("stsv:galaxy_axe", new Object[]{450, "후원 도구 스킨 토성 도끼 (손에 하나만 드는 도구)"}),
            Map.entry("stsv:galaxy_fishing_rod", new Object[]{450, "후원 도구 스킨 북두칠성 낚싯대 (손에 하나만 드는 도구)"}),
            Map.entry("stsv:galaxy_fishing_rod_cast", new Object[]{450, "후원 도구 스킨 북두칠성 낚싯대 (던짐) (손에 하나만 드는 도구)"}),
            Map.entry("stsv:magma_shovel", new Object[]{450, "후원 도구 스킨 마그마 국자 삽 (손에 하나만 드는 도구)"}));

    private RenderBudget() {}

    /** The budget of a model: its exception, or its kind's. */
    public static int budget(String model, Category kind) {
        // a 서킷 ghost is its kart seen through: nothing behind its faces can be left out, so half as many again (only
        // the one racer who races against it draws it)
        if (model.matches(".+_ghost(_gold)?")) return budget(model.replaceFirst("_ghost(_gold)?$", ""), kind) * 3 / 2;
        // a 루프 장식 (vehicle_roofs*.py): one model on the roof in place of the roof box, up to 500 faces
        if (model.contains("_roof_r_")) return 500;
        Object[] e = EXCEPTIONS.get(model);
        if (e == null && model.indexOf(':') > 0) {   // a tuning shop variant (another paint, wheel...): its stock model's exception
            int colon = model.indexOf(':');
            e = EXCEPTIONS.get(model.substring(0, colon + 1) + dev.stsv.core.vehicle.VehicleTuning.stock(model.substring(colon + 1)));
        }
        return e != null ? (Integer) e[0] : kind.faces;
    }

    /**
     * The kind of each model the items of a content pack show ("ns:name" -> kind): furniture by its cells (machines, with a
     * behavior or parts, by the tier in their model name "x_0".."x_4", their parts as parts), cosmetics as pets or worn,
     * vehicles' bodies, their wheel and their other parts (light bar looks, load stages, spinning parts).
     *
     * @param items every item of the pack (id -> its section)
     */
    public static Map<String, Category> categories(String namespace, Map<String, ConfigurationSection> items) {
        Map<String, Category> out = new LinkedHashMap<>();
        for (ConfigurationSection item : items.values()) {
            String model = item.getString("model");
            if (model == null) continue;
            ConfigurationSection f = item.getConfigurationSection("furniture");
            ConfigurationSection c = item.getConfigurationSection("cosmetic");
            ConfigurationSection v = item.getConfigurationSection("vehicle");
            ConfigurationSection j = item.getConfigurationSection("jige");
            if (j != null) {
                // a worn carrier (지게): its look on the back at each stage (the empty frame is also its item model)
                for (String s : j.getStringList("stages")) out.put(local(namespace, s), Category.CARRIER);
                out.putIfAbsent(namespace + ":" + model, Category.CARRIER);
            } else if (v != null) {
                out.put(namespace + ":" + model, Category.VEHICLE);
                if (v.getString("wheel") != null) out.put(local(namespace, v.getString("wheel")), Category.VEHICLE_WHEEL);
                List<String> shown = new java.util.ArrayList<>(v.getStringList("lights.flash"));
                if (v.getString("lights.dark") != null) shown.add(v.getString("lights.dark"));
                shown.addAll(v.getStringList("cargo.stages"));
                for (Map<?, ?> sp : v.getMapList("spinners")) if (sp.get("model") != null) shown.add(sp.get("model").toString());
                if (v.getString("fun.part.model") != null) shown.add(v.getString("fun.part.model"));   // 특별 탈것: the bull, the balloons
                for (String p : shown) out.put(local(namespace, p), Category.VEHICLE_PART);
                trainCategories(namespace, v.getConfigurationSection("train"), out);
                semiCategories(namespace, v.getConfigurationSection("semi"), out);
            } else if (f != null && (f.contains("behavior") || f.contains("parts")) && model.matches(".*_\\d+")) {
                // a machine (a behavior or parts, and a tier look in its model name): its tier looks <base>_0 .. <base>_4, and the
                // same for each spinning part; furniture with a behavior but one look (the economy's 통발) is furniture below
                String base = model.replaceFirst("_\\d+$", "");
                Category[] tiers = {Category.MACHINE_0, Category.MACHINE_1, Category.MACHINE_2, Category.MACHINE_3, Category.MACHINE_4};
                for (int t = 0; t < tiers.length; t++) out.put(namespace + ":" + base + "_" + t, tiers[t]);
                for (Map<?, ?> part : f.getMapList("parts")) {
                    Object pm = part.get("model");
                    if (pm == null) continue;
                    String pb = pm.toString().replaceFirst("^[a-z0-9_.-]+:", "").replaceFirst("^model/", "").replaceFirst("_\\d+$", "");
                    for (int t = 0; t < tiers.length; t++) out.put(namespace + ":" + pb + "_" + t, Category.MACHINE_PART);
                }
            } else if (f != null) {
                List<?> cells = f.getList("cells", List.of());
                out.putIfAbsent(namespace + ":" + model, cells.size() <= 1 ? Category.FURNITURE_SMALL : Category.FURNITURE_LARGE);
            } else if (c != null && "donation".equals(c.getString("exclusive"))) {
                // a donation piece: its model, the looks the engine shows (worn, awakened, prints, burst) and its parts
                boolean pet = "pet".equals(c.getString("slot"));
                out.put(namespace + ":" + model, pet ? Category.DONATION_PET : Category.DONATION);
                for (String key : List.of("worn", "awakened", "burst.model", "print.model")) {
                    if (c.getString(key) != null) out.put(local(namespace, c.getString(key)), pet && key.equals("awakened") ? Category.DONATION_PET : Category.DONATION);
                }
                for (String m : c.getStringList("print.models")) out.put(local(namespace, m), Category.DONATION);
                for (Map<?, ?> part : c.getMapList("parts")) {
                    for (String key : List.of("model", "awakened")) if (part.get(key) != null) out.put(local(namespace, part.get(key).toString()), Category.DONATION);
                }
            } else if (c != null) {
                boolean pet = "pet".equals(c.getString("slot"));
                out.putIfAbsent(namespace + ":" + model, pet ? Category.PET : Category.COSMETIC);
                // donation-grade looks the engine shows (a worn aura, the awakened model, footprints, a kill burst): worn
                // cosmetics' budget each (one display at a time, like any worn piece); a pet's awakened look a pet's
                for (String key : List.of("worn", "awakened", "burst.model", "print.model")) {
                    if (c.getString(key) != null) out.putIfAbsent(local(namespace, c.getString(key)), pet && key.equals("awakened") ? Category.PET : Category.COSMETIC);
                }
                for (String m : c.getStringList("print.models")) out.putIfAbsent(local(namespace, m), Category.COSMETIC);
            }
        }
        return out;
    }

    /**
     * An articulated vehicle's towed units and moving parts (vehicle.train): each trailer's body, its wheel and load
     * stages; the draft animal's legs and head; spinning parts (a flywheel, a tractor's big rear wheels) as wheels.
     */
    private static void trainCategories(String namespace, ConfigurationSection train, Map<String, Category> out) {
        if (train == null) return;
        for (Map<?, ?> t : train.getMapList("trailers")) {
            if (t.get("model") != null) out.put(local(namespace, t.get("model").toString()), Category.VEHICLE_TRAILER);
            if (t.get("wheel") != null) out.put(local(namespace, t.get("wheel").toString()), Category.VEHICLE_WHEEL);
            if (t.get("cargo") instanceof Map<?, ?> c && c.get("stages") instanceof List<?> stages) {
                for (Object st : stages) out.put(local(namespace, st.toString()), Category.VEHICLE_PART);
            }
        }
        ConfigurationSection a = train.getConfigurationSection("animal");
        if (a != null) {
            for (Map<?, ?> l : a.getMapList("legs")) if (l.get("model") != null) out.put(local(namespace, l.get("model").toString()), Category.VEHICLE_ANIMAL);
            if (a.getString("head.model") != null) out.put(local(namespace, a.getString("head.model")), Category.VEHICLE_ANIMAL);
        }
        for (Map<?, ?> p : train.getMapList("parts")) if (p.get("model") != null) out.put(local(namespace, p.get("model").toString()), Category.VEHICLE_WHEEL);
    }

    /**
     * A 5th-generation semi truck (vehicle.semi, dev.stsv.core.vehicle.SemiSpec): its cab (a part on the body), every trailer
     * kind's body, wheel and moving parts (a tarp, wings, a tank, beacons).
     */
    private static void semiCategories(String namespace, ConfigurationSection semi, Map<String, Category> out) {
        if (semi == null) return;
        if (semi.getString("cab.model") != null) out.put(local(namespace, semi.getString("cab.model")), Category.VEHICLE_PART);
        ConfigurationSection kinds = semi.getConfigurationSection("trailers");
        if (kinds == null) return;
        for (String id : kinds.getKeys(false)) {
            ConfigurationSection k = kinds.getConfigurationSection(id);
            if (k == null) continue;
            if (k.getString("model") != null) out.put(local(namespace, k.getString("model")), Category.VEHICLE_TRAILER);
            if (k.getString("wheel") != null) out.put(local(namespace, k.getString("wheel")), Category.VEHICLE_WHEEL);
            for (Map<?, ?> p : k.getMapList("parts")) if (p.get("model") != null) out.put(local(namespace, p.get("model").toString()), Category.VEHICLE_PART);
        }
    }

    /**
     * 작업기 (a pack's vehicle_tools.yml, dev.stsv.core.vehicle.VehicleToolSpec): each tool's body as a tool, its moving parts
     * and the 탑차's roller door (slats, doorway) as vehicle parts.
     */
    public static void toolCategories(String namespace, ConfigurationSection file, Map<String, Category> out) {
        if (file == null) return;
        for (String id : file.getKeys(false)) {
            ConfigurationSection v = file.getConfigurationSection(id);
            if (v == null) continue;
            for (Map<?, ?> t : v.getMapList("tools")) {
                if (t.get("model") != null) out.put(local(namespace, t.get("model").toString()), Category.VEHICLE_TOOL);
                if (t.get("parts") instanceof List<?> parts) {
                    for (Object p : parts) {
                        if (p instanceof Map<?, ?> pm && pm.get("model") != null) out.put(local(namespace, pm.get("model").toString()), Category.VEHICLE_PART);
                    }
                }
            }
            for (String k : List.of("shutter.model", "shutter.inside")) {
                if (v.getString(k) != null) out.put(local(namespace, v.getString(k)), Category.VEHICLE_PART);
            }
        }
    }

    /** "name" or "ns:name" or "ns:model/name" -> "ns:name". */
    /** A pack's cosmetic_sets.yml: each set's awakening model and flourish (the sets are the donation sets: their budget). */
    public static void setCategories(String namespace, ConfigurationSection file, Map<String, Category> out) {
        ConfigurationSection sets = file == null ? null : file.getConfigurationSection("sets");
        if (sets == null) return;
        for (String id : sets.getKeys(false)) {
            for (String key : List.of("awaken.model", "awaken.flourish")) {
                String m = sets.getString(id + "." + key);
                if (m != null) out.put(local(namespace, m), Category.DONATION);
            }
        }
    }

    private static String local(String namespace, String model) {
        String m = model.contains(":") ? model : namespace + ":" + model;
        return m.replaceFirst(":model/", ":");
    }

    /** A model's kind, or OTHER for a model no item shows as furniture, machine or cosmetic. */
    public static Category of(String model, Map<String, Category> categories) {
        Category known = categories.get(model);
        if (known != null) return known;
        // a tuning shop variant (a body in another paint, a wheel in another design) is of its stock model's kind
        int colon = model.indexOf(':');
        String stock = model.substring(0, colon + 1) + dev.stsv.core.vehicle.VehicleTuning.stock(model.substring(colon + 1));
        if (model.substring(colon + 1).startsWith("underglow_")) return Category.VEHICLE_PART;
        // a 서킷 ghost (tools/assetgen/models/kart_ghosts.py: kart_x_ghost, kart_x_ghost_gold, kart_wheel_ghost) is its kart's
        if (model.matches(".+_ghost(_gold)?")) return of(model.replaceFirst("_ghost(_gold)?$", ""), categories);
        return categories.getOrDefault(stock, Category.OTHER);
    }

    /** One line per model over budget (empty when all fit). */
    public static List<String> over(Map<String, Integer> faces, Map<String, Category> categories, Collection<String> skip) {
        List<String> out = new java.util.ArrayList<>();
        for (Map.Entry<String, Integer> m : faces.entrySet()) {
            if (skip.contains(m.getKey())) continue;
            Category k = of(m.getKey(), categories);
            int b = budget(m.getKey(), k);
            if (m.getValue() > b) {
                out.add(m.getKey() + ": 면 " + m.getValue() + "개 > 예산 " + b + " (" + k.label + "). 모델을 가볍게 하거나 "
                        + "RenderBudget 의 예산·예외를 고치세요 (docs/ART_STYLE.md 렌더 예산)");
            }
        }
        return out;
    }
}
