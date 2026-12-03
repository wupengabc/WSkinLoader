package com.wupeng.wskinloader.client.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import net.fabricmc.loader.api.FabricLoader;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;

public class ModConfig {
    private static final Logger LOGGER = LoggerFactory.getLogger("wskinloader");
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().create();
    private static final class ConfigPath {
        private static final Path VALUE = FabricLoader.getInstance().getConfigDir().resolve("wskinloader.json");
    }

    private static ModConfig INSTANCE;
    private static Path serverProfile;
    private transient Path storagePath;

    private static final Object SAVE_LOCK = new Object();
    private static long saveRevision;
    private static final Map<Path, Long> WRITTEN_REVISIONS = new HashMap<>();

    // 皮肤API配置列表（URL和别名）
    public List<ApiConfig> skinApis = new ArrayList<>();
    
    // 披风API配置列表（URL和别名）
    public List<ApiConfig> capeApis = new ArrayList<>();
    
    // 向后兼容的URL列表（已废弃，仅用于迁移）
    @Deprecated
    public List<String> skinUrls = new ArrayList<>();
    @Deprecated
    public List<String> capeUrls = new ArrayList<>();

    // Tab 列表显示头像开关
    // 描述：在Tab玩家列表中显示玩家头像
    public boolean enableTabListHeads = true;

    // Tab 头像去重开关
    // 描述：部分服务端会把玩家头像作为文字组件写进 Tab 显示名，
    //       此时原版还会在左侧再画一个头像，导致同一个玩家出现两个头像。
    //       开启后检测到显示名里已经带皮肤头像字形时，跳过原版左侧那个头像。
    public boolean skipDuplicateTabHead = true;
    
    // 玩家名称旁显示皮肤来源标签
    // 描述：在游戏世界中玩家名称标签右侧显示皮肤API来源（如"LittleSkin"、"正版"等）
    public boolean enableNameTagLabel = true;

    // 聊天 / UI 中的皮肤头像开关
    // 描述：服务端在聊天或 Tab 文本里用 player 对象组件（皮肤头像字形）时，
    //       是否把这些头像替换成 WSkinLoader 解析出的皮肤。
    //       同时覆盖社交界面、好友列表、旁观者菜单、玩家头颅方块等走
    //       PlayerSkinRenderCache 的头像。
    public boolean enableChatFaces = true;

    // 加载策略：是否优先使用 Mojang 正版皮肤/披风
    // 描述：开启（默认）时优先解析正版纹理，只有该账号没有对应纹理时才回退到自定义 API；
    //       关闭时直接使用自定义 API，不查询 Mojang。
    public boolean premiumFirst = true;

    // Mojang 服务不可用时的回退策略
    // 描述：开启（默认）时，若 Mojang 服务暂时不可用则不加载该纹理，
    //       避免用第三方皮肤覆盖正版皮肤；关闭时允许回退到自定义 API。
    public boolean keepPremiumWhenUnavailable = true;

    // 玩家覆盖配置：玩家名 -> 覆盖规则
    public Map<String, PlayerOverride> playerOverrides = new HashMap<>();

    // -------------------------------------------------------------------------
    // 内部数据类
    // -------------------------------------------------------------------------

    /**
     * API配置：包含URL和显示别名
     */
    public static class ApiConfig {
        // API的URL地址，支持 %name% 占位符
        public String url;
        
        // API的显示别名（如"LittleSkin"、"Blessing Skin"等）
        public String alias;
        
        public ApiConfig() {}
        
        public ApiConfig(String url, String alias) {
            this.url = url;
            this.alias = alias;
        }
        
        public ApiConfig deepCopy() {
            return new ApiConfig(this.url, this.alias);
        }
    }

    public static class PlayerOverride {
        // 是否跳过正版检测
        // 描述：启用后将不检查该玩家是否为正版，直接使用自定义API
        public boolean skipPremiumCheck = false;

        // 模型类型配置
        // 描述："auto" = 自动检测, "slim" = 瘦模型, "wide" = 宽模型
        public String modelType = "auto";

        // 皮肤映射来源玩家名
        // 描述：非空时用该玩家的皮肤覆盖当前玩家（留空 = 使用自己的）
        public String skinSourcePlayer = "";

        // 披风映射来源玩家名
        // 描述：非空时用该玩家的披风覆盖当前玩家（留空 = 使用自己的）
        public String capeSourcePlayer = "";

        // 皮肤配置
        // 描述：该玩家的皮肤加载规则
        public TextureOverride skin = new TextureOverride();

        // 披风配置
        // 描述：该玩家的披风加载规则
        public TextureOverride cape = new TextureOverride();

        public PlayerOverride() {}

        /** 深拷贝 */
        public PlayerOverride deepCopy() {
            PlayerOverride copy = new PlayerOverride();
            copy.skipPremiumCheck = this.skipPremiumCheck;
            copy.modelType = this.modelType;
            copy.skinSourcePlayer = this.skinSourcePlayer;
            copy.capeSourcePlayer = this.capeSourcePlayer;
            copy.skin = this.skin.deepCopy();
            copy.cape = this.cape.deepCopy();
            return copy;
        }

        /** 验证字段合法性 */
        public boolean isValid(int skinUrlCount, int capeUrlCount) {
            return skin.isValid(skinUrlCount) && cape.isValid(capeUrlCount);
        }
    }

    public static class TextureOverride {
        // 是否使用自定义 API（false = 使用正版）
        // 描述：默认关闭，优先使用 Mojang 正版皮肤/披风；
        //       开启后才强制从自定义 API 获取
        public boolean useCustomApi = false;

        public String localOutfit = "";

        // 使用哪个 API（索引，-1 表示使用所有 API 按顺序尝试）
        // 描述：指定使用第几个API（从0开始），-1表示按顺序尝试所有API直到成功
        public int apiIndex = -1;

        public TextureOverride() {}

        /** 深拷贝 */
        public TextureOverride deepCopy() {
            TextureOverride copy = new TextureOverride();
            copy.useCustomApi = this.useCustomApi;
            copy.localOutfit = this.localOutfit;
            copy.apiIndex = this.apiIndex;
            return copy;
        }

        /**
         * 验证 apiIndex 合法性。
         * apiIndex == -1 表示"全部尝试"，始终合法；
         * 否则必须在 [0, urlCount) 范围内。
         */
        public boolean isValid(int urlCount) {
            return apiIndex == -1 || (apiIndex >= 0 && apiIndex < urlCount);
        }
    }

    // -------------------------------------------------------------------------
    // ConfigData —— 配置字段的纯数据载体，用于界面编辑时的深拷贝副本
    // -------------------------------------------------------------------------

    public static class ConfigData {
        public boolean enableTabListHeads = true;
        public boolean skipDuplicateTabHead = true;
        public boolean enableNameTagLabel = true;
        public boolean enableChatFaces = true;
        public boolean premiumFirst = true;
        public boolean keepPremiumWhenUnavailable = true;
        public List<ApiConfig> skinApis = new ArrayList<>();
        public List<ApiConfig> capeApis = new ArrayList<>();
        public Map<String, PlayerOverride> playerOverrides = new HashMap<>();

        public ConfigData() {}

        /** 深拷贝自身 */
        public ConfigData deepCopy() {
            ConfigData copy = new ConfigData();
            copy.enableTabListHeads = this.enableTabListHeads;
            copy.skipDuplicateTabHead = this.skipDuplicateTabHead;
            copy.enableNameTagLabel = this.enableNameTagLabel;
            copy.enableChatFaces = this.enableChatFaces;
            copy.premiumFirst = this.premiumFirst;
            copy.keepPremiumWhenUnavailable = this.keepPremiumWhenUnavailable;
            copy.skinApis = new ArrayList<>();
            for (ApiConfig api : this.skinApis) {
                copy.skinApis.add(api.deepCopy());
            }
            copy.capeApis = new ArrayList<>();
            for (ApiConfig api : this.capeApis) {
                copy.capeApis.add(api.deepCopy());
            }
            copy.playerOverrides = new HashMap<>();
            for (Map.Entry<String, PlayerOverride> entry : this.playerOverrides.entrySet()) {
                copy.playerOverrides.put(entry.getKey(), entry.getValue().deepCopy());
            }
            return copy;
        }

        /**
         * 验证整个配置数据的合法性。
         * @return null 表示合法；否则返回第一条错误描述。
         */
        public String validate() {
            for (ApiConfig api : skinApis) {
                String error = validateApi(api);
                if (error != null) return error;
            }
            for (ApiConfig api : capeApis) {
                String error = validateApi(api);
                if (error != null) return error;
            }
            for (Map.Entry<String, PlayerOverride> entry : playerOverrides.entrySet()) {
                String name = entry.getKey();
                if (name == null || name.isBlank()) {
                    return "玩家名不能为空";
                }
                PlayerOverride override = entry.getValue();
                if (!override.isValid(skinApis.size(), capeApis.size())) {
                    return "玩家 \"" + name + "\" 的 API 索引超出范围";
                }
            }
            return null;
        }

        private static String validateApi(ApiConfig api) {
            if (api == null || api.url == null || api.url.isBlank()) return "API 地址不能为空";
            try {
                if (!isAllowedApiUrl(api.url)) return "API 地址无效或指向不允许的主机";
            } catch (IllegalArgumentException e) {
                return "API 地址格式无效";
            }
            return null;
        }
    }

    // -------------------------------------------------------------------------
    // 构造 / 单例
    // -------------------------------------------------------------------------

    public ModConfig() {
        // 默认添加LittleSkin API
        skinApis.add(new ApiConfig("https://littleskin.cn/skin/%name%.png", "LittleSkin"));
        capeApis.add(new ApiConfig("https://littleskin.cn/cape/%name%.png", "LittleSkin"));
        
        // 确保默认启用名称标签显示（修复首次安装时不显示的bug）
        this.enableNameTagLabel = true;
        this.enableTabListHeads = true;
        this.enableChatFaces = true;
        this.skipDuplicateTabHead = true;
    }

    public static ModConfig getInstance() {
        synchronized (ModConfig.class) {
            if (INSTANCE == null) {
                INSTANCE = loadInternal(ConfigPath.VALUE);
            }
            return INSTANCE;
        }
    }

    public static synchronized boolean enterServer(String address) {
        Path previous = INSTANCE == null ? ConfigPath.VALUE : INSTANCE.path();
        if (address == null || address.isBlank()) {
            serverProfile = null;
        } else {
            var server = net.minecraft.client.multiplayer.resolver.ServerAddress.parseString(address);
            String normalized = server.getHost().toLowerCase(java.util.Locale.ROOT) + ":" + server.getPort();
            var id = java.util.UUID.nameUUIDFromBytes(normalized.getBytes(java.nio.charset.StandardCharsets.UTF_8));
            serverProfile = ConfigPath.VALUE.resolveSibling("wskinloader/servers/" + id + ".json");
        }
        Path target = serverProfile != null && Files.isRegularFile(serverProfile) ? serverProfile : ConfigPath.VALUE;
        if (previous.equals(target)) return false;
        INSTANCE = loadInternal(target);
        return true;
    }

    public static synchronized boolean selectServerProfile(boolean useServerProfile) {
        if (useServerProfile && serverProfile == null) return false;
        Path target = useServerProfile ? serverProfile : ConfigPath.VALUE;
        if (getInstance().path().equals(target)) return true;
        if (useServerProfile && !Files.isRegularFile(target)) {
            ModConfig copy = new ModConfig();
            copy.storagePath = target;
            copy.applyFrom(getInstance().deepCopy());
            copy.save();
            if (!Files.isRegularFile(target)) return false;
            INSTANCE = copy;
        } else {
            INSTANCE = loadInternal(target);
        }
        return true;
    }

    private Path path() {
        return storagePath == null ? ConfigPath.VALUE : storagePath;
    }

    private static ModConfig loadInternal(Path configPath) {
        if (Files.exists(configPath)) {
            try {
                String json = Files.readString(configPath);
                ModConfig config = GSON.fromJson(json, ModConfig.class);
                if (config != null) {
                    config.storagePath = configPath;
                    // 向后兼容：确保集合字段不为 null
                    if (config.skinApis == null) config.skinApis = new ArrayList<>();
                    if (config.capeApis == null) config.capeApis = new ArrayList<>();
                    if (config.playerOverrides == null) config.playerOverrides = new HashMap<>();
                    config.skinApis.removeIf(api -> api == null || api.url == null || api.url.isBlank());
                    config.capeApis.removeIf(api -> api == null || api.url == null || api.url.isBlank());
                    config.skinApis.forEach(api -> { if (api.alias == null) api.alias = "暂无别名"; });
                    config.capeApis.forEach(api -> { if (api.alias == null) api.alias = "暂无别名"; });
                    config.playerOverrides.entrySet().removeIf(entry -> entry.getKey() == null || entry.getValue() == null);
                    for (PlayerOverride override : config.playerOverrides.values()) {
                        if (override.skin == null) override.skin = new TextureOverride();
                        if (override.cape == null) override.cape = new TextureOverride();
                        if (override.skin.localOutfit == null) override.skin.localOutfit = "";
                        if (override.cape.localOutfit == null) override.cape.localOutfit = "";
                        if (!"auto".equals(override.modelType) && !"slim".equals(override.modelType) && !"wide".equals(override.modelType)) {
                            override.modelType = "auto";
                        }
                        if (override.skinSourcePlayer == null) override.skinSourcePlayer = "";
                        if (override.capeSourcePlayer == null) override.capeSourcePlayer = "";
                        override.skinSourcePlayer = override.skinSourcePlayer.trim();
                        override.capeSourcePlayer = override.capeSourcePlayer.trim();
                    }
                    
                    // 迁移旧配置：将skinUrls/capeUrls转换为skinApis/capeApis
                    if (config.skinUrls != null && !config.skinUrls.isEmpty() && config.skinApis.isEmpty()) {
                        for (String url : config.skinUrls) {
                            String alias = guessAliasFromUrl(url);
                            config.skinApis.add(new ApiConfig(url, alias));
                        }
                        config.skinUrls.clear();
                    }
                    if (config.capeUrls != null && !config.capeUrls.isEmpty() && config.capeApis.isEmpty()) {
                        for (String url : config.capeUrls) {
                            String alias = guessAliasFromUrl(url);
                            config.capeApis.add(new ApiConfig(url, alias));
                        }
                        config.capeUrls.clear();
                    }
                    
                    // 修复：如果是从旧版本升级，确保enableNameTagLabel默认为true
                    // 这样用户不需要手动打开就能看到来源标签
                    // （GSON反序列化时，如果JSON中没有这个字段，会使用Java字段的默认值false）
                    // 我们通过检查配置文件内容来判断是否是旧版本
                    if (!json.contains("enableNameTagLabel")) {
                        config.enableNameTagLabel = true;
                    }

                    // 旧配置没有头像开关：默认开启（缺失字段会被 GSON 置为 false）
                    if (!json.contains("enableChatFaces")) {
                        config.enableChatFaces = true;
                    }
                    if (!json.contains("skipDuplicateTabHead")) {
                        config.skipDuplicateTabHead = true;
                    }

                    // 旧配置没有加载策略字段：缺失时使用默认值（正版优先、正版不可用时不回退）
                    if (!json.contains("premiumFirst")) {
                        config.premiumFirst = true;
                    }
                    if (!json.contains("keepPremiumWhenUnavailable")) {
                        config.keepPremiumWhenUnavailable = true;
                    }
                    if (!json.contains("enableNameTagLabel")
                            || !json.contains("enableChatFaces")
                            || !json.contains("skipDuplicateTabHead")
                            || !json.contains("premiumFirst")
                            || !json.contains("keepPremiumWhenUnavailable")) {
                        config.save(); // 保存更新后的配置
                    }

                    
                    return config;
                }
            } catch (IOException e) {
                LOGGER.error("[WSkinLoader] 读取配置文件失败，将使用默认配置", e);
            } catch (Exception e) {
                LOGGER.error("[WSkinLoader] 解析配置文件失败，将使用默认配置", e);
            }
        }
        ModConfig config = new ModConfig();
        config.storagePath = configPath;
        config.save();
        return config;
    }

    public void save() {
        synchronized (SAVE_LOCK) {
            writeSnapshot(path(), GSON.toJson(this), ++saveRevision);
        }
    }
    
    /**
     * 异步保存配置（用于频繁调用的场景，如运行时自动保存）
     */
    public void saveAsync() {
        synchronized (SAVE_LOCK) {
            String json = GSON.toJson(this);
            long revision = ++saveRevision;
            Path configPath = path();
            CompletableFuture.runAsync(() -> writeSnapshot(configPath, json, revision));
        }
    }

    private static void writeSnapshot(Path configPath, String json, long revision) {
        synchronized (SAVE_LOCK) {
            if (revision < WRITTEN_REVISIONS.getOrDefault(configPath, 0L)) return;
            try {
                Files.createDirectories(configPath.getParent());
                Path tempPath = configPath.resolveSibling(configPath.getFileName() + ".tmp");
                Files.writeString(tempPath, json);
                moveConfigFile(tempPath, configPath);
                WRITTEN_REVISIONS.put(configPath, revision);
            } catch (IOException e) {
                LOGGER.error("[WSkinLoader] 保存配置文件失败: {}", configPath, e);
            }
        }
    }

    // -------------------------------------------------------------------------
    // 深拷贝
    // -------------------------------------------------------------------------

    /**
     * 返回当前配置的深拷贝（ConfigData），供界面编辑使用，不影响原始实例。
     */
    public ConfigData deepCopy() {
        ConfigData copy = new ConfigData();
        copy.enableTabListHeads = this.enableTabListHeads;
        copy.skipDuplicateTabHead = this.skipDuplicateTabHead;
        copy.enableNameTagLabel = this.enableNameTagLabel;
        copy.enableChatFaces = this.enableChatFaces;
        copy.premiumFirst = this.premiumFirst;
        copy.keepPremiumWhenUnavailable = this.keepPremiumWhenUnavailable;
        copy.skinApis = new ArrayList<>();
        for (ApiConfig api : this.skinApis) {
            copy.skinApis.add(api.deepCopy());
        }
        copy.capeApis = new ArrayList<>();
        for (ApiConfig api : this.capeApis) {
            copy.capeApis.add(api.deepCopy());
        }
        copy.playerOverrides = new HashMap<>();
        for (Map.Entry<String, PlayerOverride> entry : this.playerOverrides.entrySet()) {
            copy.playerOverrides.put(entry.getKey(), entry.getValue().deepCopy());
        }
        return copy;
    }

    /**
     * 将 ConfigData 的所有字段写回本实例（保存前调用）。
     */
    public void applyFrom(ConfigData data) {
        this.enableTabListHeads = data.enableTabListHeads;
        this.skipDuplicateTabHead = data.skipDuplicateTabHead;
        this.enableNameTagLabel = data.enableNameTagLabel;
        this.enableChatFaces = data.enableChatFaces;
        this.premiumFirst = data.premiumFirst;
        this.keepPremiumWhenUnavailable = data.keepPremiumWhenUnavailable;
        this.skinApis = new ArrayList<>();
        for (ApiConfig api : data.skinApis) {
            this.skinApis.add(api.deepCopy());
        }
        this.capeApis = new ArrayList<>();
        for (ApiConfig api : data.capeApis) {
            this.capeApis.add(api.deepCopy());
        }
        this.playerOverrides = new HashMap<>();
        for (Map.Entry<String, PlayerOverride> entry : data.playerOverrides.entrySet()) {
            this.playerOverrides.put(entry.getKey(), entry.getValue().deepCopy());
        }
    }

    // -------------------------------------------------------------------------
    // 便捷方法
    // -------------------------------------------------------------------------

    /** 获取玩家的覆盖配置 */
    public PlayerOverride getPlayerOverride(String playerName) {
        return playerOverrides.get(playerName);
    }

    /** 添加或更新玩家覆盖配置 */
    public void setPlayerOverride(String playerName, PlayerOverride override) {
        playerOverrides.put(playerName, override);
        save();
    }

    /** 移除玩家覆盖配置 */
    public void removePlayerOverride(String playerName) {
        playerOverrides.remove(playerName);
        save();
    }
    
    // -------------------------------------------------------------------------
    // 辅助方法
    // -------------------------------------------------------------------------
    
    /**
     * 从URL猜测别名
     */
    private static String guessAliasFromUrl(String url) {
        if (url == null || url.isEmpty()) return "暂无别名";
        if (url.contains("littleskin.cn")) return "LittleSkin";
        if (url.contains("blessing.skin")) return "Blessing Skin";
        if (url.contains("mojang.com") || url.contains("minecraft.net")) return "正版";
        return "暂无别名";
    }

    private static void moveConfigFile(Path tempPath, Path configPath) throws IOException {
        try {
            Files.move(tempPath, configPath, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (java.nio.file.AtomicMoveNotSupportedException e) {
            Files.move(tempPath, configPath, StandardCopyOption.REPLACE_EXISTING);
        }
    }

    public static boolean isAllowedApiUrl(String value) {
        if (value == null || value.isBlank() || value.length() > 512) return false;
        try {
            java.net.URI uri = java.net.URI.create(value.replace("%name%", "player"));
            String scheme = uri.getScheme();
            String host = uri.getHost();
            if (!"http".equalsIgnoreCase(scheme) && !"https".equalsIgnoreCase(scheme)) {
                return false;
            }
            if (host == null || host.isBlank() || uri.getRawUserInfo() != null || uri.getRawFragment() != null) {
                return false;
            }
            int port = uri.getPort();
            if (port != -1 && (port < 1 || port > 65535)) return false;
            if (host.startsWith("[") && host.endsWith("]")) host = host.substring(1, host.length() - 1);
            if (host.equalsIgnoreCase("localhost") || host.endsWith(".localhost") || host.endsWith(".local")) return false;
            if (isIpLiteral(host)) {
                for (java.net.InetAddress address : java.net.InetAddress.getAllByName(host)) {
                    if (!isPublicAddress(address.getAddress())) return false;
                }
            }
            return true;
        } catch (IllegalArgumentException | java.io.IOException e) {
            return false;
        }
    }

    public static boolean isPublicAddress(byte[] bytes) {
        if (bytes.length == 4) {
            int a = bytes[0] & 255, b = bytes[1] & 255;
            return !(a == 0 || a == 10 || a == 127 || (a == 169 && b == 254)
                    || (a == 172 && b >= 16 && b <= 31) || (a == 192 && b == 168)
                    || (a == 100 && b >= 64 && b <= 127) || (a == 192 && b == 0)
                    || (a == 198 && (b == 18 || b == 19)) || a >= 224);
        }
        if (bytes.length != 16) return false;
        // The well-known NAT64 prefix is safe only when its embedded IPv4 is public.
        if (bytes[0] == 0 && bytes[1] == 0x64 && bytes[2] == (byte) 0xFF && bytes[3] == (byte) 0x9B) {
            for (int i = 4; i < 12; i++) if (bytes[i] != 0) return false;
            return isPublicAddress(java.util.Arrays.copyOfRange(bytes, 12, 16));
        }
        boolean allZero = true;
        for (byte value : bytes) allZero &= value == 0;
        if (allZero || bytes[15] == 1 && allZeroExceptLoopbackPrefix(bytes)) return false;
        int first = bytes[0] & 255, second = bytes[1] & 255;
        if ((first & 0xFE) == 0xFC || (first == 0xFE && (second & 0xC0) == 0x80)
                || first == 0xFF || (first == 0x20 && second == 0x01 && (bytes[2] & 255) == 0x0D && bytes[3] == 0xB8)
                || first == 0 || (first == 0x20 && second == 0x01 && (bytes[2] & 255) == 0 && (bytes[3] & 255) == 0)) return false;
        boolean mapped = true;
        for (int i = 0; i < 10; i++) mapped &= bytes[i] == 0;
        mapped &= bytes[10] == (byte) 0xFF && bytes[11] == (byte) 0xFF;
        if (mapped) return isPublicAddress(java.util.Arrays.copyOfRange(bytes, 12, 16));
        // Exclude transition/tunneling and special-use prefixes, matching DNS checks.
        return (first & 0xE0) == 0x20 && !(first == 0x20 && second == 0x02)
                && !(first == 0x20 && second == 0x01
                && ((bytes[2] & 255) == 0 || (bytes[2] & 255) == 1 || (bytes[2] & 255) == 0x0D));
    }

    private static boolean allZeroExceptLoopbackPrefix(byte[] bytes) {
        for (int i = 0; i < 15; i++) if (bytes[i] != 0) return false;
        return true;
    }

    private static boolean isIpLiteral(String host) {
        return host.indexOf(':') >= 0 || host.matches("[0-9.]+");
    }
}
