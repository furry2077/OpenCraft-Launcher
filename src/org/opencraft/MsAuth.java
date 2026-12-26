package org.opencraft;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URLEncoder;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 微软正版登录：设备码 → Xbox Live → XSTS → Minecraft 令牌 → 档案。
 * 只需要用户自己注册的 Azure「应用程序(客户端) ID」，不需要 secret。
 */
public final class MsAuth {

    private static final String DC_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/devicecode";
    private static final String TOKEN_URL = "https://login.microsoftonline.com/consumers/oauth2/v2.0/token";
    private static final String XBL_URL = "https://user.auth.xboxlive.com/user/authenticate";
    private static final String XSTS_URL = "https://xsts.auth.xboxlive.com/xsts/authorize";
    private static final String MC_URL = "https://api.minecraftservices.com/authentication/login_with_xbox";
    private static final String PROFILE_URL = "https://api.minecraftservices.com/minecraft/profile";
    private static final String SCOPE = "XboxLive.signin offline_access";
    private static final String FORM = "application/x-www-form-urlencoded";
    private static final String JSON = "application/json";

    private MsAuth() {
    }

    /** 设备码信息。 */
    public static final class Device {
        public String userCode = "";
        public String deviceCode = "";
        public String verifyUrl = "https://www.microsoft.com/link";
        public int interval = 5;
    }

    /** 登录结果。 */
    public static final class Account {
        public String name = "";
        public String uuid = "";
        public String accessToken = "";
        public String refreshToken = "";
    }

    public interface Cancel {
        boolean cancelled();
    }

    public static Device start(String clientId) throws IOException {
        String body = "client_id=" + enc(clientId) + "&scope=" + enc(SCOPE);
        Map<String, Object> o = Json.obj(Json.parse(Http.post(DC_URL, body, FORM, null)));
        Device d = new Device();
        d.userCode = Json.str(o.get("user_code"));
        d.deviceCode = Json.str(o.get("device_code"));
        String v = Json.str(o.get("verification_uri"));
        if (!v.isEmpty()) d.verifyUrl = v;
        long iv = Json.num(o.get("interval"));
        if (iv > 0 && iv < 60) d.interval = (int) iv;
        if (d.deviceCode == null || d.deviceCode.isEmpty()) {
            String desc = Json.str(o.get("error_description"));
            throw new IOException("设备码申请失败："
                    + (desc.isEmpty() ? "检查 client id 是否填对，以及「允许公共客户端流」是否设为是" : desc));
        }
        return d;
    }

    /** 轮询等待用户在浏览器里完成登录，成功后一路换到 Minecraft 令牌。 */
    public static Account await(Device dev, String clientId, Cancel cancel,
                               java.util.function.Consumer<String> log) throws IOException {
        String msa = pollDeviceCode(dev, clientId, cancel);
        if (log != null) log.accept("[微软] 已拿到 Microsoft 令牌，正在换 Xbox Live ...");

        Map<String, Object> xbl = Json.obj(Json.parse(Http.post(XBL_URL,
                "{\"Properties\":{\"AuthMethod\":\"RPS\",\"SiteName\":\"user.auth.xboxlive.com\",\"RpsTicket\":\"d="
                        + msa + "\"},\"RelyingParty\":\"http://auth.xboxlive.com\",\"TokenType\":\"JWT\"}",
                JSON, null)));
        String xblToken = Json.str(xbl.get("Token"));
        if (xblToken.isEmpty()) throw new IOException("Xbox Live 认证失败：" + Json.str(xbl.get("Message")));
        Map<String, Object> dc = Json.obj(xbl.get("DisplayClaims"));
        List<Map<String, Object>> xui = Json.arrObj(dc.get("xui"));
        String uhs = xui.isEmpty() ? "" : Json.str(xui.get(0).get("uhs"));

        String xstsBody = "{\"Properties\":{\"SandboxId\":\"RETAIL\",\"UserTokens\":[\"" + xblToken
                + "\"]},\"RelyingParty\":\"rp://api.minecraftservices.com/\",\"TokenType\":\"JWT\"}";
        Map<String, Object> xsts = Json.obj(Json.parse(Http.post(XSTS_URL, xstsBody, JSON, null)));
        String xstsToken = Json.str(xsts.get("Token"));
        if (xstsToken.isEmpty()) {
            long xerr = Json.num(xsts.get("XErr"));
            String msg;
            if (xerr == 2148916233L) {
                msg = "这个微软账号还没有 Xbox 档案：先用它登录 xbox.com 建一次档案";
            } else if (xerr == 2148916238L) {
                msg = "这是未成年账号：需要家长在 Microsoft 家庭组里批准后才能登录";
            } else {
                msg = "XSTS 被拒绝（XErr=" + xerr + "）";
            }
            throw new IOException(msg);
        }
        if (log != null) log.accept("[微软] Xbox 认证通过，正在换 Minecraft 令牌 ...");

        String ident = "XBL3.0 x=" + uhs + ";" + xstsToken;
        Map<String, Object> mc = Json.obj(Json.parse(Http.post(MC_URL,
                "{\"identityToken\":\"" + ident + "\"}", JSON, null)));
        String mcToken = Json.str(mc.get("access_token"));
        if (mcToken.isEmpty()) throw new IOException("Minecraft 令牌获取失败（可能没有 Java 版）");

        Map<String, String> h = new LinkedHashMap<>();
        h.put("Authorization", "Bearer " + mcToken);
        Map<String, Object> prof = Json.obj(Json.parse(Http.text(PROFILE_URL, h)));
        String name = Json.str(prof.get("name"));
        String uuid = Json.str(prof.get("id"));
        if (name.isEmpty()) {
            throw new IOException("这个账号没有 Minecraft: Java 版档案（需要先购买，或名字还没生效）");
        }

        Account a = new Account();
        a.name = name;
        a.uuid = uuid;
        a.accessToken = mcToken;
        if (log != null) log.accept("[微软] 登录成功：" + name);
        return a;
    }

    private static String pollDeviceCode(Device dev, String clientId, Cancel cancel) throws IOException {
        long deadline = System.currentTimeMillis() + 15 * 60 * 1000L;
        while (System.currentTimeMillis() < deadline) {
            if (cancel != null && cancel.cancelled()) throw new IOException("已取消登录");
            Http.sleep(dev.interval * 1000L);
            if (cancel != null && cancel.cancelled()) throw new IOException("已取消登录");
            String body = "grant_type=" + enc("urn:ietf:params:oauth:grant-type:device_code")
                    + "&client_id=" + enc(clientId) + "&device_code=" + enc(dev.deviceCode);
            Map<String, Object> o = Json.obj(Json.parse(Http.post(TOKEN_URL, body, FORM, null)));
            String err = Json.str(o.get("error"));
            if (err.isEmpty()) {
                String tok = Json.str(o.get("access_token"));
                if (!tok.isEmpty()) return tok;
            }
            if ("authorization_pending".equals(err)) continue;
            if ("slow_down".equals(err)) {
                dev.interval += 5;
                continue;
            }
            String desc = Json.str(o.get("error_description"));
            throw new IOException("登录失败：" + (desc.isEmpty() ? err : desc));
        }
        throw new IOException("等待登录超时，请重试");
    }

    private static String enc(String s) {
        try {
            return URLEncoder.encode(s == null ? "" : s, "UTF-8");
        } catch (UnsupportedEncodingException e) {
            return s;
        }
    }
}
