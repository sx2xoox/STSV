package dev.stsv.economy;

import dev.stsv.core.content.ContentPack;
import dev.stsv.core.gui.menu.MenuSpec;
import dev.stsv.economy.job.JobSpec;
import dev.stsv.economy.job.MachineSpec;
import dev.stsv.economy.request.RequestSpec;
import dev.stsv.economy.event.EventSpec;
import dev.stsv.economy.shop.ShopCatalog;
import org.bukkit.Material;
import org.bukkit.configuration.ConfigurationSection;
import org.bukkit.configuration.file.YamlConfiguration;
import org.junit.jupiter.api.Test;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * The economy content pack is consistent: every item an YAML file names exists (vanilla or ours), every
 * item has its icon or model, menus load with correctly sized backgrounds whose cells match the layout,
 * every message the code uses is in messages.yml, every command is in plugin.yml.
 */
class ContentTest {

    static final Path PACK = Path.of(System.getProperty("stsv.content")).resolve("economy");

    static YamlConfiguration yaml(String file) {
        return YamlConfiguration.loadConfiguration(PACK.resolve(file).toFile());
    }

    static Set<String> ourItems() {
        Set<String> ids = new HashSet<>();
        try (Stream<Path> s = Files.list(PACK.resolve("items"))) {
            for (Path f : s.toList()) for (String k : YamlConfiguration.loadConfiguration(f.toFile()).getKeys(false)) ids.add("economy:" + k);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return ids;
    }

    /** Items of the core content (stsv:...): cosmetics and the like. */
    static Set<String> coreItems() {
        Set<String> ids = new HashSet<>();
        try (Stream<Path> s = Files.list(Path.of(System.getProperty("stsv.content")).resolve("../../content/stsv/items").normalize())) {
            for (Path f : s.toList()) for (String k : YamlConfiguration.loadConfiguration(f.toFile()).getKeys(false)) ids.add("stsv:" + k);
        } catch (Exception e) {
            throw new RuntimeException(e);
        }
        return ids;
    }

    /** "#economy:<group>" inputs of machines.yml (filled when it is read) */
    static final Set<String> GROUPS = new HashSet<>();

    static boolean exists(String id, Set<String> ours) {
        if (id.startsWith("#economy:")) return GROUPS.contains(id);
        if (id.startsWith("economy:")) return ours.contains(id);
        if (id.startsWith("#")) return List.of("#logs", "#small_flowers", "#planks", "#minecraft:logs", "#minecraft:planks",
                "#saplings", "#leaves", "#stone_crafting_materials").contains(id);
        if (id.startsWith("stsv:")) return Files.exists(Path.of(System.getProperty("stsv.content")).resolve("../../content/stsv"));
        // a vanilla item with components (minecraft:enchanted_book[stored_enchantments={mending:1}]): its material
        Material m = Material.matchMaterial(id.indexOf('[') > 0 ? id.substring(0, id.indexOf('[')) : id);
        return m != null && !m.isLegacy() && m != Material.AIR;   // isItem() needs a running server
    }

    /** A title id in two files: the later file silently wins (the 4세대 shop's 재벌 once hid the achievement's). */
    @Test
    void titleIdsAreUnique() throws Exception {
        Map<String, String> seen = new java.util.HashMap<>();
        List<String> bad = new ArrayList<>();
        try (Stream<Path> s = Files.list(PACK.resolve("titles"))) {
            for (Path f : s.filter(x -> x.toString().endsWith(".yml")).sorted().toList()) {
                for (String k : YamlConfiguration.loadConfiguration(f.toFile()).getKeys(false)) {
                    String before = seen.put(k, f.getFileName().toString());
                    if (before != null) bad.add(k + ": " + before + " · " + f.getFileName());
                }
            }
        }
        assertTrue(bad.isEmpty(), "title ids in two files: " + bad);
    }

    /** A key written twice in one menu (two buttons on one letter) silently loses the first: the 1강 tab once became the back button. */
    @Test
    void menusHaveNoDuplicateKeys() throws Exception {
        org.yaml.snakeyaml.LoaderOptions o = new org.yaml.snakeyaml.LoaderOptions();
        o.setAllowDuplicateKeys(false);
        List<String> bad = new ArrayList<>();
        try (Stream<Path> s = Files.walk(PACK)) {
            for (Path f : s.filter(x -> x.toString().endsWith(".yml")).toList()) {
                try {
                    new org.yaml.snakeyaml.Yaml(o).load(Files.readString(f));
                } catch (org.yaml.snakeyaml.constructor.DuplicateKeyException e) {
                    bad.add(PACK.relativize(f) + ": " + e.getProblem());
                }
            }
        }
        assertTrue(bad.isEmpty(), "duplicate keys: " + bad);
    }

    @Test
    void everyDataFileParsesAndNamesRealItems() throws java.io.IOException {
        Set<String> ours = ourItems();
        List<String> problems = new ArrayList<>();

        Map<String, EventSpec> events = EventSpec.parse(yaml("events.yml"), problems);
        ShopCatalog shop = ShopCatalog.parse(yaml("shop.yml"), problems);
        JobSpec jobs = JobSpec.parse(yaml("jobs.yml"), problems);
        Map<String, MachineSpec> machines = MachineSpec.parse(yaml("machines.yml"), problems);
        // fish groups: every member exists, every group is used by a recipe, and a recipe's "#economy:x" is a group
        Map<String, MachineSpec.Group> groups = MachineSpec.groups(yaml("machines.yml"), problems);
        GROUPS.clear();
        GROUPS.addAll(groups.keySet().stream().map(k -> "#" + k).toList());
        RequestSpec requests = RequestSpec.parse(yaml("requests.yml"), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));

        for (String id : shop.sell().keySet()) if (!exists(id, ours)) problems.add("shop sell: " + id);
        for (var g : shop.goods()) {
            switch (g.kind()) {
                case "item" -> { if (!exists(g.id(), ours)) problems.add("shop buy: " + g.id()); }
                case "cosmetic" -> { if (!coreItems().contains(g.id())) problems.add("shop cosmetic: " + g.id()); }
                case "title" -> { if (!yaml("titles/titles.yml").contains(g.id().replace("economy:", ""))) problems.add("shop title: " + g.id()); }
                default -> problems.add("shop kind: " + g.kind());
            }
        }
        for (var m : shop.merchant().goods()) if (!exists(m.id(), ours)) problems.add("merchant: " + m.id());
        // 상점: 구매 · 판매 → 카테고리 → 품목. Every category fits the one row (구매 with the 상인 행렬's place),
        // has an icon and goods, and every item the shop buys is in exactly one 판매 category
        assertTrue(shop.sellCategories().size() <= ShopCatalog.MAX_SELL_CATEGORIES && shop.buyCategories().size() + 1 <= ShopCatalog.MAX_BUY_CATEGORIES);
        assertEquals(List.of("minerals", "farm", "fish", "materials", "crafts", "foodstuff", "dishes"),
                shop.sellCategories().stream().map(ShopCatalog.Category::id).toList());
        assertEquals(List.of("tools", "machines", "seeds", "supplies", "furniture", "vehicles", "cosmetics", "titles"),
                shop.buyCategories().stream().map(ShopCatalog.BuyCategory::id).toList());
        // 가구: every Japanese-style piece of the core (content/stsv/items/furniture_japanese.yml) on the first page, then every
        // retro Korean piece (furniture_retro_room, _kitchen, _yard) on the next, in the files' order, one at a time; the shop
        // does not buy furniture back
        ShopCatalog.BuyCategory furniture = shop.buyCategories().stream().filter(c -> c.id().equals("furniture")).findFirst().orElseThrow();
        Path items = Path.of(System.getProperty("stsv.content")).resolve("../../content/stsv/items").normalize();
        java.util.function.Function<String, List<String>> ids = f -> YamlConfiguration.loadConfiguration(items.resolve(f).toFile())
                .getKeys(false).stream().map(k -> "stsv:" + k).toList();
        List<String> japanese = ids.apply("furniture_japanese.yml");
        List<String> retro = new ArrayList<>();
        for (String g : List.of("room", "kitchen", "yard")) retro.addAll(ids.apply("furniture_retro_" + g + ".yml"));
        assertEquals(30, japanese.size());
        assertEquals(30, retro.size());
        List<String> brisbane = new ArrayList<>();
        for (String g : List.of("veranda", "yard", "room")) brisbane.addAll(ids.apply("furniture_brisbane_" + g + ".yml"));
        assertEquals(30, brisbane.size());
        List<String> pieces = new ArrayList<>(japanese);
        pieces.addAll(retro);
        pieces.addAll(brisbane);
        // then the 그림 그리기 easel on a fourth page (after the Brisbane set on the third) (the canvas and the brush are 생활 용품, many at a time)
        List<String> easel = ids.apply("furniture_easel.yml");
        assertEquals(List.of("stsv:easel"), easel);
        pieces.addAll(easel);
        assertEquals(pieces, furniture.goods().stream().map(ShopCatalog.Good::id).toList());
        assertTrue(furniture.goods().stream().allMatch(g -> g.kind().equals("item") && g.amount() == 1), "one piece a purchase");
        assertTrue(furniture.single(), "no shift-click 8 at once: a 20,000 G piece by mistake");
        assertTrue(shop.buyCategories().stream().filter(c -> !c.id().equals("furniture") && !c.id().equals("vehicles"))
                .noneMatch(ShopCatalog.BuyCategory::single), "only the furniture and the vehicles");
        // each set on a page of its own (36 list cells a page): the retro set starts the second page
        assertEquals(List.of(30, 60, 90), furniture.pages());
        List<Integer> cells = furniture.cells(36);
        assertEquals(36 + 36 + 36 + 1, cells.size(), "30 + 6 empty cells on each of the first three pages, then the easel");
        assertEquals(0, (int) cells.get(0));
        for (int i = 30; i < 36; i++) assertEquals(-1, (int) cells.get(i), "the rest of the first page is empty");
        assertEquals(30, (int) cells.get(36), "the retro set from the second page's first cell");
        for (int i = 66; i < 72; i++) assertEquals(-1, (int) cells.get(i), "the rest of the second page is empty");
        assertEquals(60, (int) cells.get(72), "the Brisbane set from the third page's first cell");
        for (int i = 102; i < 108; i++) assertEquals(-1, (int) cells.get(i), "the rest of the third page is empty");
        assertEquals(90, (int) cells.get(108), "the easel on the fourth page");
        ShopCatalog.BuyCategory supplies = shop.buyCategories().stream().filter(c -> c.id().equals("supplies")).findFirst().orElseThrow();
        assertTrue(supplies.goods().stream().anyMatch(g -> g.id().equals("stsv:blank_canvas") && g.price() <= 500), "a canvas is cheap");
        assertTrue(supplies.goods().stream().anyMatch(g -> g.id().equals("stsv:paint_brush")));
        // vehicles: generations 1-4 and the boats 1-4 are sold, one at a time
        ShopCatalog.BuyCategory vehicles = shop.buyCategories().stream().filter(c -> c.id().equals("vehicles")).findFirst().orElseThrow();
        assertTrue(vehicles.single(), "one vehicle a purchase");
        assertEquals(List.of("stsv:jige", "stsv:hand_cart", "stsv:cargo_bicycle", "stsv:ox_cart", "stsv:delivery_scooter", "stsv:power_tiller",
                        "stsv:cargo_van", "stsv:light_truck", "stsv:combine",
                        "stsv:mini_bus", "stsv:village_bus", "stsv:limousine_bus",
                        "economy:store_license_alley", "economy:store_license_standard", "economy:store_license_large", "stsv:raft", "stsv:rowboat", "stsv:fishing_boat", "stsv:coastal_boat"),
                vehicles.goods().stream().map(ShopCatalog.Good::id).toList());
        assertTrue(pieces.contains(furniture.icon()), "a piece is the icon");
        for (String id : pieces) if (shop.sell().containsKey(id)) problems.add("furniture is not sold to the shop: " + id);
        assertTrue(furniture.goods().stream().allMatch(g -> g.price() <= 10000), "every piece 10,000 G at most");
        assertEquals(Map.of("stsv:torii", 10000L, "stsv:maneki_neko", 7777L, "stsv:stepping_stones", 500L, "stsv:kotatsu", 10000L),
                furniture.goods().stream().filter(g -> List.of("stsv:torii", "stsv:maneki_neko", "stsv:stepping_stones", "stsv:kotatsu").contains(g.id()))
                        .collect(java.util.stream.Collectors.toMap(ShopCatalog.Good::id, ShopCatalog.Good::price)));
        List<String> inCategories = new ArrayList<>();
        for (var c : shop.sellCategories()) {
            if (c.items().isEmpty() || !exists(c.icon(), ours)) problems.add("sell category " + c.id());
            inCategories.addAll(c.items());
        }
        // every item the shop buys is in one category; the 손질대's old goods (sell.legacy) have no tab: sold from the inventory only
        YamlConfiguration shopYaml = yaml("shop.yml");
        List<String> tabbed = shop.sell().keySet().stream().filter(id -> !shopYaml.contains("sell.legacy.items." + id)).toList();
        assertEquals(tabbed, inCategories, "each sold item in one category");
        assertEquals(12, shop.sell().size() - tabbed.size(), "the 12 old 손질대 goods (북어포 and the fisher's own line, nine of the old goods, are made again: they have their tab)");
        // 치장: the core's 치장 뽑기 instead of goods; no cosmetic is sold directly any more
        assertTrue(shop.buyCategories().stream().anyMatch(c -> c.id().equals("cosmetics") && c.gacha() && c.goods().isEmpty()));
        assertTrue(shop.goods().stream().noneMatch(g -> g.kind().equals("cosmetic")), "cosmetics come from the gacha");
        for (var c : shop.buyCategories()) {
            if (c.gacha()) {
                if (!coreItems().contains(c.icon())) problems.add("buy category " + c.id() + " icon");
                continue;
            }
            if (c.goods().isEmpty() ||!(exists(c.icon(), ours) || coreItems().contains(c.icon()))) problems.add("buy category " + c.id());
            boolean vanity = c.goods().getFirst().vanity();
            if (c.goods().stream().anyMatch(g -> g.vanity() != vanity)) problems.add("buy category " + c.id() + " mixes items with cosmetics/titles");
        }
        if (!exists(shop.merchant().icon(), ours)) problems.add("merchant icon");
        for (var j : jobs.jobs().values()) {
            if (!exists(j.icon(), ours)) problems.add("job icon: " + j.icon());
            if (!machines.containsKey(j.machine())) problems.add("job machine: " + j.machine());
            if (j.finds() != null) {
                for (var d : j.finds().drops().values()) for (String id : d) if (!exists(id, ours)) problems.add("job find: " + id);
            }
        }
        for (var g : groups.values()) {
            for (String id : g.items()) if (!exists(id, ours)) problems.add("group " + g.id() + ": " + id);
            boolean used = machines.values().stream().flatMap(x -> x.recipes().stream()).anyMatch(r -> r.inputs().containsKey("#" + g.id()));
            if (!used) problems.add("group not used: " + g.id());
        }
        for (MachineSpec m : machines.values()) {
            if (!exists(m.item(), ours)) problems.add("machine item: " + m.item());
            // the six job machines have their job; the press and the 각인대 (no upgrades) are for everyone (no job)
            if (m.job() == null ? !(m.id().equals("press") || m.fixed()) : !jobs.jobs().containsKey(m.job())) problems.add("machine job: " + m.job());
            for (var r : m.recipes()) {
                if (!exists(r.output(), ours)) problems.add(m.id() + " out: " + r.output());
                for (String in : r.inputs().keySet()) if (!exists(in, ours)) problems.add(m.id() + " in: " + in);
            }
            // every tier of the machine and its parts has a model (a machine without upgrades: tier 0 only)
            for (int t = 0; t < (m.fixed() ? 1 : 4); t++) {
                if (!Files.exists(PACK.resolve("models/" + m.model() + "_" + t + ".bbmodel"))) problems.add(m.id() + " model tier " + t);
                for (String part : m.parts()) if (!Files.exists(PACK.resolve("models/" + part + "_" + t + ".bbmodel"))) problems.add(m.id() + " part " + part + "_" + t);
            }
            // every good sells: the shop's base price is what machine XP is counted from (the 각인대 makes things to use, not to sell)
            if (!m.fixed()) for (var r : m.recipes()) if (!shop.sell().containsKey(r.output()) && !materials().contains(r.output()))
                problems.add(m.id() + " good not in the shop: " + r.output());
        }
        // stocks: six industries of seven companies, each industry a job, news for every industry
        dev.stsv.economy.stock.StockSpec stocks = dev.stsv.economy.stock.StockSpec.parse(yaml("stocks.yml"), problems);
        dev.stsv.economy.stock.NewsSpec news = dev.stsv.economy.stock.NewsSpec.parse(yaml("news.yml"), problems);
        assertEquals(6, stocks.industries().size());
        assertEquals(42, stocks.companies().size());
        for (var i : stocks.industries().values()) {
            if (!jobs.jobs().containsKey(i.job())) problems.add("stock industry job: " + i.job());
            if (!exists(i.icon(), ours)) problems.add("stock industry icon: " + i.icon());
            long n = stocks.companies().values().stream().filter(c -> c.industry().equals(i.id())).count();
            if (n != 7) problems.add(i.id() + ": " + n + " companies");
            if (!news.causes().containsKey(i.id())) problems.add("news for " + i.id());
            else for (boolean up : new boolean[]{true, false}) if (news.causes().get(i.id()).get(up).size() < 12) problems.add("news " + i.id() + " " + up);
        }
        if (stocks.companies().values().stream().map(c -> c.name()).distinct().count() != 42) problems.add("company names must differ");
        for (String id : stocks.companies().keySet()) {
            if (!Files.exists(PACK.resolve("assets/economy/items/gui/logo_" + id + ".json"))) problems.add("company logo: " + id);
        }
        for (var e : requests.pool()) if (!exists(e.item(), ours)) problems.add("request: " + e.item());
        for (var c : requests.community()) if (!exists(c.item(), ours)) problems.add("community: " + c.item());
        assertTrue(problems.isEmpty(), String.join("\n", problems));

        // fishing: 104 fish (98 our own items, 3 vanilla, 3 kept from the old finds; 6 of ours the boats' 떼물고기), each group's title exists
        dev.stsv.economy.fishing.FishSpec fish = dev.stsv.economy.fishing.FishSpec.parse(yaml("fish.yml"), problems);
        assertEquals(104, fish.species().size());
        assertEquals(6, fish.species().values().stream().filter(dev.stsv.economy.fishing.FishSpec.Species::boatOnly).count(), "6 떼물고기");
        YamlConfiguration titles = yaml("titles/titles.yml");
        for (var s : fish.species().values()) {
            if (!exists(s.item(), ours)) problems.add("fish item: " + s.item());
            if (!fish.groups().containsKey(s.group())) problems.add("fish group: " + s.id() + " " + s.group());
            if (!shop.sell().containsKey(s.item())) problems.add("fish not in the shop: " + s.item());
        }
        for (var g : fish.groups().values()) if (g.title() == null || !titles.contains(g.title().substring(g.title().indexOf(':') + 1))) problems.add("fish title: " + g.title());
        if (!titles.contains("master_angler")) problems.add("title master_angler");
        assertEquals(3, fish.species().values().stream().filter(x -> x.item().startsWith("minecraft:")).count(), "cod, salmon, pufferfish");

        // the shape: 6 jobs, 6 finds, 8 special materials, 149 job machine goods + 9 press goods (the 손질대's 4 tier items, its
        // 연마 진주, its 북어포 and the 9 goods of the fisher's own line among them), 12 old 손질대 goods (예전 물건: the shop buys them, nothing makes them), 6 job machines + the press, the
        // 통발 and the 가두리, 3 crates of catch (원양 조업: fish.yml net), 32 crop items (15 seeds, 17 harvests), 98 fish
        assertEquals(6, jobs.jobs().size());
        assertEquals(6 + 8 + 158 + 12 + 7 + 12 + 7 + 2 + 3 + 32 + 98 + 4 + 1 + 12 + 1 + 18 + 21 + 50 + 63 + 23 + 139 + 6 + 4 + 1 + 161 + 9 + 5, ours.size(),
                "6 finds + 8 specials + 158 goods + 12 4세대 goods + 7 4세대 materials + 12 old goods + 7 machines + 2 fishing gear + 3 crates of catch + 32 crop items + 98 fish (6 떼물고기) + 4 장신구 (the one base item, box, fragment, 용궁 상자) + 1 골드 스킨북 상자 + 12 버스 분실물 (10 kinds, a spoiled lunchbox, a keepsake ball) + 1 버스 선물 (배) + 18 숨은 비밀 물건 (13 + 족보, 빛바랜 사진, 페인트 조각, 삐삐, 삐삐의 편지) + 21 화투방 (섯다 패 20장 + 뒷면) + 50 도박장 (items/gamble.yml: 탁자 2, 소품 7, 패 21, 칩 5, 주사위, 사발, 주사위 컵, 버튼 11, 화이트보드) + 63 도박장 별관 (세븐 포커 · 바카라 테이블 2, 트럼프 53, 바카라 칩 3, 버튼 5) + 23 버스 손님이 든 물건 (items/bus.yml bus_hold_*: 닭과 날개 편 닭, 21가지) + 139 편의점 (items/store.yml: 가구 26, 상품 33, 상자 5, 소품 4, 지폐 · 동전 6, 버튼 20, 스캐너, 조끼; 3차: 발주 단말기, 신분증, 점장 · 야간 조끼; §17: 가구 상태 12, 손에 드는 것 11, 엎지른 음료 2단계 · 미끄럼 주의 · 열린 상자 5, 다시 버튼; 영수증 2; 마무리: 유리문, 24시 스티커, 장바구니 · 빈 바구니, 점검표) + 6 편의점 2차 (items/store_extra.yml: 권리증 3, 근무자가 받는 음식 3 (사탕, 바나나우유, 폐기 삼각김밥)) + 4 글자가 번진 종이 (items/newcomer.yml) + 1 직원 교본 (items/drivers.yml) + 161 회사 (items/factory.yml: 설계도, 공장 지게차, 팔레트 144 (중급 · 고급 48, 명품 36), 대형 카고 트럭 5 (디자인 5종), 수입 원자재 상자 + 예전 큰 상자, 회사 부품 2, 공정 화면 조각 6) + 9 일꾼 (items/hands.yml: 숙소, 계약서 3, 범위 말뚝, 갱도 입구, 곳간, 어창, 광차) + 5 신화 강화 (items/mythic.yml: 각인대, 강화대, 망치, 신화의 원석, 메아리 결계석)");
        assertEquals(8, machines.size());   // 6 job machines, the press, the 각인대
        assertEquals(158 + 12 + 7 + 2, machines.values().stream().flatMap(x -> x.recipes().stream()).map(MachineSpec.Recipe::output).distinct().count());
        YamlConfiguration legacy = yaml("shop.yml");
        Set<String> oldGoods = new HashSet<>();
        for (String k : legacy.getConfigurationSection("sell.legacy.items").getKeys(false)) oldGoods.add(JobSpec.norm(k));
        assertTrue(legacy.getBoolean("sell.legacy.legacy"), "the old goods have no tab");
        assertEquals(12, oldGoods.size());
        // every special material is an item of ours, and the shop does not buy it (players trade it)
        for (String sp : jobs.specials().keySet()) {
            if (!exists(sp, ours)) problems.add("special item: " + sp);
            if (shop.sell().containsKey(sp)) problems.add("the shop buys the special " + sp);
        }
        assertTrue(events.keySet().containsAll(List.of("shortage", "crash", "harvest", "merchant", "tax_audit")));
        assertFalse(Files.exists(PACK.resolve("season.yml")), "no season plan any more");
        // every job product can actually be made: by a recipe, a machine, a job drop or a fishing rod
        Set<String> makeable = new HashSet<>();
        for (var s : fish.species().values()) makeable.add(s.item());
        makeable.add("economy:pearl");
        for (MachineSpec m : machines.values()) for (var r : m.recipes()) makeable.add(r.output());
        for (var j : jobs.jobs().values()) {
            if (j.finds() == null) continue;
            for (var d : j.finds().drops().values()) makeable.addAll(d);
        }
        YamlConfiguration recipes = yaml("recipes/jobs.yml");
        for (String k : recipes.getKeys(false)) {
            ConfigurationSection r = recipes.getConfigurationSection(k);
            String result = r.isConfigurationSection("result") ? r.getString("result.item") : r.getString("result");
            makeable.add(JobSpec.norm(result));
            for (String in : r.getStringList("ingredients")) if (!exists(JobSpec.norm(in), ours)) problems.add("recipe " + k + ": " + in);
            if (r.contains("input") && !exists(JobSpec.norm(r.getString("input")), ours)) problems.add("recipe " + k + ": " + r.getString("input"));
            ConfigurationSection keys = r.getConfigurationSection("keys");
            if (keys != null) for (String key : keys.getKeys(false)) if (!exists(JobSpec.norm(keys.getString(key)), ours)) problems.add("recipe " + k + ": " + keys.getString(key));
        }
        // crops: harvests make things, seeds come from shops or drops; every crop has its models
        YamlConfiguration crops = yaml("crops/crops.yml");
        assertEquals(17, crops.getKeys(false).size(), "17 crops");
        for (String k : crops.getKeys(false)) {
            var spec = dev.stsv.core.crop.CropSpec.parse("economy", k, crops.getConfigurationSection(k));
            if (!exists(spec.seed(), ours)) problems.add("crop " + k + " seed: " + spec.seed());
            for (var d : spec.harvest()) {
                if (!exists(d.item(), ours)) problems.add("crop " + k + " harvest: " + d.item());
                makeable.add(d.item());
            }
            for (String model : spec.models()) {
                if (!Files.exists(PACK.resolve("models/" + model.substring(model.indexOf('/') + 1) + ".bbmodel"))) problems.add("crop model " + model);
            }
            // replanting needs a seed: a regrowing plant stays, anything else must drop at least one of its seed
            if (spec.regrow() < 0 && spec.harvest().stream().noneMatch(d -> d.item().equals(spec.seed()) && d.min() >= 1)) {
                problems.add("crop " + k + " cannot replant itself");
            }
            if (!spec.harvest().getFirst().item().equals(spec.produce())) problems.add("crop " + k + " produce");
            if (spec.extra().containsKey("job") && !jobs.jobs().containsKey(spec.extra().get("job"))) problems.add("crop job " + spec.extra().get("job"));
        }
        for (var g : shop.goods()) if (g.kind().equals("item")) makeable.add(g.id());
        makeable.addAll(jobs.specials().keySet());   // special materials: found by harvesting, fishing or mining (jobs.yml specials)
        // crates of catch: what a boat's net brings up (fish.yml net: the seas), each an item of ours; sold only at a harbour
        var net = dev.stsv.economy.fishing.NetSpec.parse(yaml("fish.yml").getConfigurationSection("net"), problems);
        assertEquals(3, net.zones().size(), "연안 · 근해 · 원양");
        for (var z : net.zones()) {
            if (!exists(z.item(), ours)) problems.add("net zone " + z.id() + ": " + z.item());
            makeable.add(z.item());
        }
        for (var g : shop.goods()) for (var z : net.zones()) if (g.id().equals(z.item())) problems.add("the shop must not trade a crate of catch: " + g.id());
        // 장신구 (items/accessories.yml): the box (the shop sells it) gives them, the 용궁 상자 the fragments; the chest comes from fishing
        for (String id : ours) if (id.startsWith("economy:acc_") || id.equals("economy:accessory") || id.equals("economy:dragon_chest")) makeable.add(id);
        // 운전 교본 (items/drivers.yml): drivers bring it back from their runs (DriverModule), the shop never trades it
        if (shop.sell().containsKey("economy:driver_manual")) problems.add("the shop buys the 운전 교본");
        for (var g : shop.goods()) if (g.id().equals("economy:driver_manual")) problems.add("the shop sells the 운전 교본");
        makeable.add("economy:driver_manual");
        // 화투방 (items/hwatu.yml): the 섯다 cards are only drawn in the table screen, nobody is ever given one, the shop never trades them
        for (String id : ours) if (id.startsWith("economy:hwatu_")) {
            if (shop.sell().containsKey(id)) problems.add("the shop buys a hwatu card: " + id);
            makeable.add(id);
        }
        // 도박장 (items/gamble.yml, its 별관's pcard_* · poker_table · baccarat_* too): tables and props the hall's builder places, display models the tables show; nobody is given one
        for (String id : ours) if (id.startsWith("economy:gamble_") || id.startsWith("economy:pcard_") || id.startsWith("economy:baccarat_")
                || id.equals("economy:poker_table")) {
            if (shop.sell().containsKey(id)) problems.add("the shop buys a 도박장 piece: " + id);
            makeable.add(id);
        }
        // 편의점 (items/store.yml): furniture the store's builder places, goods and props its logic shows; nobody is given one
        for (String id : ours) if (id.startsWith("economy:store_")) {
            if (shop.sell().containsKey(id)) problems.add("the shop buys a 편의점 piece: " + id);
            makeable.add(id);
        }
        // 마을버스 분실물 (items/bus.yml): passengers leave them on the bus (bus.yml events.lost.kinds), nothing else makes them, the shop never trades them
        var lost = dev.stsv.economy.bus.BusSpec.parse(yaml("bus.yml"), problems).events().lost();
        for (var k : lost.kinds().values()) {
            List<String> forms = new ArrayList<>(List.of(k.item(false)));
            if (k.spoil() > 0) forms.add(k.item(true));
            if (k.keepsake()) forms.add(k.keepsakeItem());
            for (String id : forms) {
                if (!exists(id, ours)) problems.add("lost item: " + id);
                if (shop.sell().containsKey(id)) problems.add("the shop buys a lost item: " + id);
                makeable.add(id);
            }
        }
        for (String id : ours) if (id.startsWith("economy:lost_") && !makeable.contains(id) && !yaml("items/secrets.yml").contains(id.substring(8))) problems.add("a lost item no kind leaves: " + id);
        for (String title : lost.titles().keySet()) if (!titles.contains(title.substring(title.indexOf(':') + 1))) problems.add("lost title: " + title);
        // 버스 선물: what a passenger hands the driver (bus.yml types.*.gifts) is an item that exists; 배 comes from nowhere else,
        // and only the 할머니, the 시장 아줌마 and the 농부 give it (the dog walker gives nothing)
        YamlConfiguration busYaml = yaml("bus.yml");
        for (String type : busYaml.getConfigurationSection("types").getKeys(false)) {
            for (Map<?, ?> g : busYaml.getMapList("types." + type + ".gifts")) {
                String id = JobSpec.norm(String.valueOf(g.get("item")));
                if (!exists(id, ours)) problems.add("bus gift of " + type + ": " + id);
                if (id.equals("economy:pear") && !Set.of("grandma", "market", "farmer").contains(type)) problems.add("only the 할머니 · 시장 아줌마 · 농부 give pears, not " + type);
                makeable.add(id);
            }
        }
        if (!makeable.contains("economy:pear")) problems.add("no passenger gives economy:pear");
        // 합승 대화 (bus_scenes.yml): a scene's gift to the driver is an item that exists; a pear only from those who give pears
        var busScenes = dev.stsv.economy.bus.BusScenes.parse(yaml("bus_scenes.yml"), dev.stsv.economy.bus.BusSpec.parse(busYaml, new ArrayList<>()), problems);
        for (var sc : busScenes.scenes().values()) {
            if (sc.effect().gift() == null) continue;
            String id = JobSpec.norm(sc.effect().gift().item());
            if (!exists(id, ours)) problems.add("bus scene gift of " + sc.id() + ": " + id);
            if (id.equals("economy:pear") && sc.cast().stream().noneMatch(Set.of("grandma", "market", "farmer")::contains)) problems.add("a pear from scene " + sc.id());
        }
        // 마을버스 손님이 든 물건 (items/bus.yml bus_hold_*, bus.yml types.*.hold / hold-off / hold-fly): only a passenger mannequin
        // holds one, nobody is ever given one, the shop never trades them; every one is held by some kind, and each kind's
        // are items of ours with their model
        var busSpec = dev.stsv.economy.bus.BusSpec.parse(busYaml, problems);
        Set<String> held = new java.util.HashSet<>();
        for (var t : busSpec.types().values()) for (String id : t.hold().ids()) {
            if (!exists(id, ours)) problems.add("bus hold of " + t.id() + ": " + id);
            if (!id.startsWith("economy:bus_hold_")) problems.add("a passenger holds a real item: " + t.id() + " " + id);
            held.add(id);
        }
        for (String id : ours) if (id.startsWith("economy:bus_hold_")) {
            if (!held.contains(id)) problems.add("no passenger holds " + id);
            if (shop.sell().containsKey(id)) problems.add("the shop buys a held prop: " + id);
            for (var g : shop.goods()) if (g.id().equals(id)) problems.add("the shop sells a held prop: " + id);
            if (!Files.exists(PACK.resolve("models/" + id.substring(8) + ".bbmodel"))) problems.add(id + ": no model");
            makeable.add(id);
        }
        // 숨은 비밀 (items/secrets.yml): only the secrets' own code gives them (by id, in secret/), the shop never trades them
        String secretCode;
        try (var files = java.nio.file.Files.walk(java.nio.file.Path.of("src/main/java/dev/stsv/economy/secret"))) {
            StringBuilder b = new StringBuilder();
            for (var f : files.filter(f -> f.toString().endsWith(".java")).toList()) b.append(java.nio.file.Files.readString(f));
            for (var f : java.nio.file.Files.list(PACK.resolve("secrets")).toList()) b.append(java.nio.file.Files.readString(f));
            secretCode = b.toString();
        }
        for (String key : yaml("items/secrets.yml").getKeys(false)) {
            String id = "economy:" + key;
            if (!secretCode.contains(key)) problems.add("no secret gives " + id);
            if (shop.sell().containsKey(id)) problems.add("the shop buys a secret item: " + id);
            makeable.add(id);
        }
        // 글자가 번진 종이 (items/newcomer.yml): only that secret's code gives them; they may be traded on, the shop never buys them
        for (String key : yaml("items/newcomer.yml").getKeys(false)) {
            String id = "economy:" + key;
            if (!secretCode.contains(key)) problems.add("no secret gives " + id);
            if (shop.sell().containsKey(id)) problems.add("the shop buys a secret item: " + id);
            makeable.add(id);
        }
        // 회사 (items/factory.yml): the factory packs the pallets, the 설계도 comes from /관리자 회사 설계도; the shop trades neither
        var factory = dev.stsv.economy.factory.FactorySpec.parse(yaml("factory.yml"), problems);
        for (String key : yaml("items/factory.yml").getKeys(false)) {
            String id = "economy:" + key;
            if (!key.equals("factory_blueprint") && !key.equals("factory_forklift") && !key.matches("cargo_truck(_[a-z]+)?") && !key.matches("import_(goods|crate)") && !key.equals("tin_can") && !key.equals("vehicle_parts") && !key.startsWith("factory_ui_") && !factory.palletIds().contains(id)) problems.add("no factory packs " + id);
            if (shop.sell().containsKey(id)) problems.add("the shop buys a factory item: " + id);
            for (var g : shop.goods()) if (g.id().equals(id)) problems.add("the shop sells a factory item: " + id);
            makeable.add(id);
        }
        // 일꾼 (items/hands.yml): the 숙소 · 창고 · 갱도 입구 are sold in the shop's 일꾼 row, the 계약서 only in the 신화 상점 (mythic.yml
        // shop, for +25 stones), the 범위 말뚝 comes from a farmer's screen; the shop buys none of them
        var hands = dev.stsv.economy.hand.HandSpec.parse(yaml("hands.yml"), problems);
        Set<String> mythicShop = new HashSet<>();
        for (var row : yaml("mythic.yml").getMapList("shop")) mythicShop.add(String.valueOf(row.get("item")));
        for (String key : yaml("items/hands.yml").getKeys(false)) {
            String id = "economy:" + key;
            boolean sold = shop.goods().stream().anyMatch(g -> g.id().equals(id));
            boolean contract = hands.byContract(id) != null;
            if (contract && !mythicShop.contains(id)) problems.add("the 신화 상점 does not sell " + id);
            if (contract && sold) problems.add("a 계약서 for G: " + id);
            if (!contract && !id.equals(hands.stake()) && !sold) problems.add("the shop does not sell the 일꾼 item " + id);
            if (shop.sell().containsKey(id)) problems.add("the shop buys a 일꾼 item: " + id);
            makeable.add(id);
        }
        for (var j : hands.jobs().values()) if (!mythicShop.contains(j.contract())) problems.add("no 계약서 of " + j.id() + " in the 신화 상점");
        for (String id : ours) if (!makeable.contains(id) && !oldGoods.contains(id)) problems.add("nobody can make " + id);
        for (String id : oldGoods) if (makeable.contains(id)) problems.add("an old good is made again: " + id + " (move it out of sell.legacy)");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void everyItemHasItsArt() throws Exception {
        List<String> problems = new ArrayList<>();
        try (Stream<Path> s = Files.list(PACK.resolve("items"))) {
            for (Path f : s.toList()) {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(f.toFile());
                for (String k : y.getKeys(false)) {
                    String tex = y.getString(k + ".texture"), model = y.getString(k + ".model");
                    if (tex != null) {
                        Path png = PACK.resolve("textures/" + tex + ".png");
                        if (!Files.exists(png)) problems.add(k + ": textures/" + tex + ".png");
                        else {
                            BufferedImage im = ImageIO.read(png.toFile());
                            // an animated icon (with its .png.mcmeta) is 16 wide, its frames stacked: 16 x 16n
                            boolean animated = Files.exists(PACK.resolve("textures/" + tex + ".png.mcmeta"));
                            if (im.getWidth() != 16 || (animated ? im.getHeight() % 16 != 0 : im.getHeight() != 16))
                                problems.add(k + ": icon must be 16x16" + (animated ? " frames" : ""));
                        }
                    } else if (model != null) {
                        if (!Files.exists(PACK.resolve("models/" + model + ".bbmodel"))) problems.add(k + ": models/" + model + ".bbmodel");
                    } else {
                        problems.add(k + ": no texture or model");
                    }
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    @Test
    void menusLoadAndTheirBackgroundsMatchTheLayout() throws Exception {
        List<String> problems = new ArrayList<>();
        List<MenuSpec> menus = MenuSpec.loadAll(List.of(new ContentPack("economy", "economy", PACK)), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        assertEquals(63, menus.size());   // 일꾼 11 (/직원 고르기, 일꾼 목록, 숙소, 일꾼 셋 (농사 · 낚시 · 채광), 고르기, 범위, 곳간, 어창, 광차); 신화 상점 1; 공장 6 (투입 · 포장 · 입고장 · 출하 랙 · 수출 계약 게시판 · 사무실: theme factory); 직원 1 (목록: the people background; the one-worker screen went in 3.184.0, 해고 is on the list); 땅 3 (지도 · 구성원 · 금고); 주식 시장 정보 (the stocks background); 수첩 (the mail background); 점프맵 코스 고르기 removed with 점프맵; 도박장 칩 창 1 (the mail background; the old 화투방 방 목록 · 판 screens are gone: tables are played in the hall); 도장 (the people background); 버스 내비 and 길라잡이 share the mail background; the hub is 7 menus (the first screen, 4 category pages, 2 minigame pages); 장신구 4 (칸 · 공방 · 효과 · 분해); 인물 도감
        for (MenuSpec m : menus) {
            // the button grid is mirror-symmetric, row by row (the machine's lanes are fixed by its code; their
            // empty cells hold arrows, so they read as full rows)
            if (!m.id().equals("economy:machine")) {
                for (String row : m.layout()) {
                    String used = row.replaceAll("[^.]", "#");
                    assertEquals(new StringBuilder(used).reverse().toString(), used, m.id() + " row " + row + " is symmetric");
                }
            }
            // the shop's category rows hold as many categories as ShopCatalog allows on that side
            if (m.id().equals("economy:shop_buy")) assertEquals(ShopCatalog.MAX_BUY_CATEGORIES, m.slots(m.list()).size());
            if (m.id().equals("economy:shop_sell")) assertEquals(ShopCatalog.MAX_SELL_CATEGORIES, m.slots(m.list()).size());
            assertTrue(m.background() != null, m.id() + " has a background");
            BufferedImage im = ImageIO.read(PACK.resolve("assets/economy/textures/" + m.background().getKey() + ".png").toFile());
            // every slot used by the layout is drawn as a cell (its centre differs from the felt around it);
            // panel px -> picture texels for a framed menu (its picture reaches beyond the panel and may be finer)
            MenuSpec.Frame f = m.frame();
            java.util.function.IntBinaryOperator at = (px, py) -> im.getRGB((px + f.left()) * f.scale(), (py + f.top()) * f.scale());
            assertEquals(m.pictureSize()[0], im.getWidth(), m.id() + " picture width");
            int felt = at.applyAsInt(4 + 1, 17 + 9 + 18 * (m.rows() - 1) - 9 + 3);
            for (int slot = 0; slot < m.rows() * 9; slot++) {
                char ch = m.layout().get(slot / 9).charAt(slot % 9);
                int x = 7 + 18 * (slot % 9), y = 17 + 18 * (slot / 9);
                int edge = at.applyAsInt(x, y + 9);
                if (ch == '.') continue;
                assertTrue(edge != at.applyAsInt(x + 9, y + 9) || edge != felt, m.id() + " slot " + slot + " is drawn");
            }
            for (MenuSpec.Button b : m.buttons().values()) {
                if (b.on().icon() == null) continue;
                String ns = b.on().icon().getNamespace(), key = b.on().icon().getKey();
                Path def = ns.equals("economy") ? PACK.resolve("assets/economy/items/" + key + ".json")
                        : Path.of(System.getProperty("stsv.content")).resolve("../../content/stsv/assets/stsv/items/" + key + ".json").normalize();
                // a custom item's own model works too (the pack builder writes items/<id>.json for every item), and so does
                // any 3D model as "model/<name>" (PackBuilder.convertModels writes items/model/<name>.json for every bbmodel)
                boolean bare = ns.equals("economy") && key.startsWith("model/")
                        && Files.exists(PACK.resolve("models/" + key.substring(6) + ".bbmodel"));
                assertTrue(Files.exists(def) || bare || (ns.equals("economy") && ourItems().contains("economy:" + key))
                        || (ns.equals("stsv") && coreItems().contains("stsv:" + key)), m.id() + " button icon " + b.on().icon());
            }
        }
    }

    /** The lane picker (자동 + every recipe) and the recipe book fit the list of economy:machine_recipes, or the menu pages it. */
    @Test
    void theRecipeBookShowsEveryRecipe() throws Exception {
        List<String> problems = new ArrayList<>();
        MenuSpec book = MenuSpec.loadAll(List.of(new ContentPack("economy", "economy", PACK)), problems).stream()
                .filter(m -> m.id().equals("economy:machine_recipes")).findFirst().orElseThrow();
        int slots = book.slots(book.list()).size();
        boolean pages = book.buttons().values().stream().anyMatch(b -> b.action().equals("page:next"))
                && book.buttons().values().stream().anyMatch(b -> b.action().equals("page:prev"));
        for (MachineSpec m : MachineSpec.parse(yaml("machines.yml"), problems).values()) {
            if (m.recipes().size() + 1 > slots && !pages)
                problems.add(m.id() + ": 자동 + " + m.recipes().size() + " recipes in " + slots + " list slots and no page buttons");
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    private static final Pattern KEY = Pattern.compile("Lang\\.(?:msg|mm|raw|item|items)\\(\\s*\"([a-z][a-z0-9.-]+)\"");
    private static final Pattern REFUSAL = Pattern.compile("return \"([a-z]+\\.[a-z0-9-]+)\";");

    @Test
    void everyMessageTheCodeUsesExists() throws Exception {
        YamlConfiguration messages;
        try (var in = getClass().getResourceAsStream("/messages.yml")) {
            messages = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        YamlConfiguration core;
        try (var in = dev.stsv.core.STSVPlugin.class.getResourceAsStream("/messages.yml")) {
            core = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        List<String> missing = new ArrayList<>();
        int found = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                String src = Files.readString(f);
                for (Pattern p : List.of(KEY, REFUSAL)) {
                    Matcher m = p.matcher(src);
                    while (m.find()) {
                        found++;
                        String k = m.group(1);
                        if (!messages.contains(k) && !core.contains(k)) missing.add(f.getFileName() + ": " + k);
                    }
                }
            }
        }
        assertTrue(found > 200, "found " + found);
        // keys built at run time
        for (java.time.DayOfWeek w : java.time.DayOfWeek.values()) if (!messages.contains("weekday." + w)) missing.add("weekday." + w);
        for (String w : List.of("night", "dawn", "dusk", "rain", "thunder", "fullmoon")) if (!messages.contains("codex.when." + w)) missing.add("codex.when." + w);
        for (int r = 1; r <= 3; r++) if (!messages.contains("stock.risk." + r)) missing.add("stock.risk." + r);
        // 일꾼 (HandModule): each work's names and lists, the 창고 tiers
        for (String j : List.of("farm", "fish", "mine")) {
            for (String k : List.of("hand.bin.", "hand.bin-info.", "hand.hired.", "hand.rate.")) {
                if (!messages.contains(k + j)) missing.add(k + j);
            }
        }
        for (String j : List.of("farm", "mine")) {
            for (String k : List.of("hand.filter-lore.", "hand.filter-info.")) if (!messages.contains(k + j)) missing.add(k + j);
        }
        for (String st : List.of("rest", "work", "no-dorm", "land", "no-bin", "no-entrance", "no-water", "no-zone", "full", "wait-crop")) {
            if (!messages.contains("hand.state." + st)) missing.add("hand.state." + st);
        }
        for (int t = 0; t <= dev.stsv.economy.hand.HandSpec.MAX_TIER; t++) if (!messages.contains("hand.tier." + t)) missing.add("hand.tier." + t);
        // 신화의 주괴: one line per colour band (the looks' model numbers 0..5)
        for (int b = 0; b <= 5; b++) if (!messages.contains("mythic.stone-band-" + b)) missing.add("mythic.stone-band-" + b);
        for (String r : List.of("market_buy", "market_cancel", "market_expired", "buy_order", "buy_order_return", "auction_unsold", "auction_win", "auction_cancel",
                "trade", "trade_cancel", "stall_release", "stall_evicted", "mission", "mission_bonus")) {
            if (!messages.contains("mail.reason." + r)) missing.add("mail.reason." + r);
        }
        assertTrue(missing.isEmpty(), String.join("\n", missing));
    }

    @Test
    void everyCommandIsDeclaredAndRegistered() throws Exception {
        YamlConfiguration plugin;
        try (var in = getClass().getResourceAsStream("/plugin.yml")) {
            plugin = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        Set<String> declared = plugin.getConfigurationSection("commands").getKeys(false);
        String commands = Files.readString(Path.of("src/main/java/dev/stsv/economy/Commands.java"));
        Matcher m = Pattern.compile("eco\\.command\\(\"([^\"]+)\"").matcher(commands);
        Set<String> registered = new HashSet<>();
        while (m.find()) registered.add(m.group(1));
        assertEquals(declared, registered);
        for (String n : declared) assertTrue(n.codePoints().allMatch(c -> c >= 0xAC00 && c <= 0xD7A3), "Korean command: " + n);
    }

    @Test
    void configDefaultsLiveInConfigYml() throws Exception {
        YamlConfiguration defaults;
        try (var in = getClass().getResourceAsStream("/config.yml")) {
            defaults = YamlConfiguration.loadConfiguration(new InputStreamReader(in, StandardCharsets.UTF_8));
        }
        Pattern read = Pattern.compile("eco\\.getConfig\\(\\)\\.get(?:String|Boolean|Int|Double|Long)\\(\"([a-z0-9.\\-]+)\"(,?)");
        List<String> problems = new ArrayList<>();
        int reads = 0;
        try (Stream<Path> files = Files.walk(Path.of("src/main/java"))) {
            for (Path f : files.filter(p -> p.toString().endsWith(".java")).toList()) {
                Matcher m = read.matcher(Files.readString(f));
                while (m.find()) {
                    reads++;
                    if (!defaults.contains(m.group(1))) problems.add(f.getFileName() + ": " + m.group(1));
                    if (!m.group(2).isEmpty()) problems.add(f.getFileName() + ": code default for " + m.group(1));
                }
            }
        }
        assertTrue(reads >= 5, "reads " + reads);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /**
     * missions.yml: parses clean, counts only stats that are really counted, names real jobs and items,
     * every job has its own daily and weekly missions, and a full set can always be drawn.
     */
    @Test
    void missionsFitEveryJob() throws Exception {
        List<String> problems = new ArrayList<>();
        var spec = dev.stsv.economy.mission.MissionSpec.parse(yaml("missions.yml"), problems);
        JobSpec jobs = JobSpec.parse(yaml("jobs.yml"), problems);
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        Set<String> ours = ourItems();
        Set<String> stats = new HashSet<>(List.of("ores_mined", "crops_harvested", "animals_bred", "fish_caught", "rare_finds",
                "machine_made", "job_xp", "shop_sold", "shop_income", "requests_done", "stock_trades", "market_sold",
                "playtime", "mob_kills", "blocks_broken", "blocks_placed",
                // counted for the "try something new" missions (README "미션"): PeopleModule, DockModule, CodexModule, TradeModule, StampModule
                "people_met", "people_new", "dock_sales", "codex_new", "trades_direct", "tournaments"));
        for (String j : jobs.jobs().keySet()) stats.add("made_" + j);
        for (var period : dev.stsv.economy.mission.MissionSpec.Period.values()) {
            var k = spec.kind(period);
            assertEquals(3, k.count(), period + " count");
            for (var m : k.missions().values()) {
                String at = period + " " + m.id();
                if (!stats.contains(m.stat())) problems.add(at + ": stat " + m.stat());
                if (m.job() != null && !jobs.jobs().containsKey(m.job())) problems.add(at + ": job " + m.job());
                if (!exists(m.icon(), ours)) problems.add(at + ": icon " + m.icon());
                if (m.reward().isEmpty()) problems.add(at + ": no reward");
                for (var i : m.reward().items()) if (!exists(i.id(), ours)) problems.add(at + ": item " + i.id());
                // a made_<job> mission belongs to that job; a job_xp mission is for one job and says which
                if (m.stat().startsWith("made_") && !m.stat().equals("made_" + m.job())) problems.add(at + ": made_ of another job");
                if (m.stat().equals("job_xp") && (m.job() == null || !m.name().startsWith(jobs.jobs().get(m.job()).name()))) problems.add(at + ": job_xp name");
            }
            for (var i : k.bonus().items()) if (!exists(i.id(), ours)) problems.add(period + " bonus item " + i.id());
            for (String j : jobs.jobs().keySet()) {
                if (k.ofJob(j).isEmpty()) problems.add(period + ": no mission for " + j);
                // whatever job mission comes first, the missions for everyone still fill the set
                for (var first : k.ofJob(j)) {
                    long open = k.general().stream().map(dev.stsv.economy.mission.MissionSpec.Mission::group).distinct()
                            .filter(g -> !g.equals(first.group())).count();
                    if (open < k.count() - 1) problems.add(period + " " + first.id() + ": too few missions for everyone");
                }
            }
            for (int seed = 0; seed < 200; seed++) {
                for (String j : new ArrayList<>(jobs.jobs().keySet()) {{ add(null); }}) {
                    var set = dev.stsv.economy.mission.MissionSpec.draw(k, j, new java.util.Random(seed));
                    if (set.size() != k.count()) problems.add(period + " " + j + ": drew " + set.size());
                }
            }
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
        // the menu: one row of the list for each period
        MenuSpec menu = MenuSpec.loadAll(List.of(new ContentPack("economy", "economy", PACK)), problems).stream()
                .filter(m -> m.id().equals("economy:missions")).findFirst().orElseThrow();
        List<Integer> list = menu.slots(menu.list());
        assertEquals(spec.daily().count() + spec.weekly().count(), list.size());
        // daily missions fill the first row of the list, weekly the second
        assertEquals(List.of(list.get(0) / 9, list.get(spec.daily().count()) / 9 - 1), List.of(list.get(spec.daily().count() - 1) / 9, list.get(0) / 9));
    }

    /**
     * Every job machine can work alone: it has goods of its own made from raw things only (no other
     * machine's goods), and no good has a second recipe that only routes round another machine (new goods,
     * not new ways to old ones). The press takes only leftovers. Times range from quick to long, and the
     * still's aged drinks are its slowest.
     */
    @Test
    void machinesWorkWithoutTheOthers() {
        Map<String, MachineSpec> machines = MachineSpec.parse(yaml("machines.yml"), new ArrayList<>());
        Map<String, String> madeOn = new java.util.HashMap<>();
        for (MachineSpec m : machines.values()) for (var r : m.recipes()) madeOn.putIfAbsent(r.output(), m.id());
        List<String> problems = new ArrayList<>();
        for (MachineSpec m : machines.values()) {
            java.util.function.Predicate<MachineSpec.Recipe> alone = r -> r.inputs().keySet().stream()
                    .allMatch(in -> !madeOn.containsKey(in) || madeOn.get(in).equals(m.id()));
            long n = m.recipes().stream().filter(alone).count();
            if (n < 5 && !m.fixed()) problems.add(m.id() + ": only " + n + " recipes without other machines");
            // a good made by two recipes of one machine: only the bulk kind (same inputs, more at once) is allowed, and the 손질대's
            // tier items (2026-11: one 생선살 of a rarity from each price band of that rarity's fish, every route one fish group)
            Map<String, List<MachineSpec.Recipe>> same = new java.util.HashMap<>();
            for (var r : m.recipes()) same.computeIfAbsent(r.output(), k -> new ArrayList<>()).add(r);
            for (var e : same.entrySet()) {
                boolean bands = m.id().equals("fish_bench") && e.getValue().stream()
                        .allMatch(r -> r.inputs().size() == 1 && r.inputs().keySet().iterator().next().startsWith("#economy:fish_"));
                if (!bands && e.getValue().stream().map(r -> r.inputs().keySet()).distinct().count() > 1) problems.add(m.id() + " " + e.getKey() + ": two routes");
            }
            int quick = (int) m.recipes().stream().filter(r -> r.seconds() <= 60).count();
            int slow = (int) m.recipes().stream().filter(r -> r.seconds() >= 300).count();
            if (!m.fixed() && (quick == 0 || (!m.id().equals("press") && slow == 0))) problems.add(m.id() + ": times " + quick + " quick, " + slow + " slow");
        }
        for (var r : machines.get("press").recipes()) {
            for (String in : r.inputs().keySet()) {
                if (!(in.startsWith("minecraft:") || in.startsWith("#") || madeOn.getOrDefault(in, "").equals("press"))) problems.add("press takes " + in);
            }
        }
        // every vanilla tag a recipe takes has a name in the messages (the recipe book shows it)
        YamlConfiguration messages = YamlConfiguration.loadConfiguration(
                java.nio.file.Path.of("src/main/resources/messages.yml").toFile());
        for (MachineSpec m : machines.values()) {
            for (var r : m.recipes()) {
                for (String in : r.inputs().keySet()) {
                    if (in.startsWith("#") && !in.startsWith("#economy:") && !messages.contains("machine.tag." + in.substring(1).replace("minecraft:", "")))
                        problems.add(m.id() + ": no name for the tag " + in + " (machine.tag." + in.substring(1) + ")");
                }
            }
        }
        MachineSpec still = machines.get("still");
        double agedMin = still.recipes().stream().filter(MachineSpec.Recipe::aging).mapToDouble(MachineSpec.Recipe::seconds).min().orElse(0);
        if (agedMin < 600) problems.add("still: an aged drink in " + agedMin + " s");
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** A fish item's name has its rarity's colour (fish.yml rarities), the one the catch message uses, wherever the item is defined. */
    @Test
    void fishNamesWearTheirRarityColour() throws Exception {
        YamlConfiguration fish = yaml("fish.yml");
        Map<String, String> names = new java.util.HashMap<>();
        try (Stream<Path> s = Files.list(PACK.resolve("items"))) {
            for (Path f : s.toList()) {
                YamlConfiguration y = YamlConfiguration.loadConfiguration(f.toFile());
                for (String k : y.getKeys(false)) names.put("economy:" + k, y.getString(k + ".name", ""));
            }
        }
        List<String> problems = new ArrayList<>();
        ConfigurationSection species = fish.getConfigurationSection("species");
        for (String id : species.getKeys(false)) {
            String item = species.getString(id + ".item", "economy:" + id);
            if (!item.startsWith("economy:")) continue;
            String colour = fish.getString("rarities." + species.getString(id + ".rarity") + ".color", "?");
            String name = names.getOrDefault(item, "");
            if (!name.toLowerCase(java.util.Locale.ROOT).startsWith("<" + colour.toLowerCase(java.util.Locale.ROOT) + ">"))
                problems.add(item + " " + name + " (want " + colour + ")");
        }
        assertTrue(problems.isEmpty(), String.join("\n", problems));
    }

    /** 4세대 재료 (jobs.yml materials): made by 4강 machines, not bought by the shop or the dock (like the special materials). */
    static java.util.Set<String> materials() {
        var m = yaml("jobs.yml").getConfigurationSection("materials");
        return m == null ? java.util.Set.of() : m.getKeys(false);
    }
}
