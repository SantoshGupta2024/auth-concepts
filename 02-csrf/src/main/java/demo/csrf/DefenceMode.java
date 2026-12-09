package demo.csrf;

public enum DefenceMode {

    NONE("unset", false, false, false,
            "No defence: no token, no Origin check, and no SameSite unless the baseline option is ticked."),
    SAMESITE_LAX("lax", false, false, false,
            "Session cookie SameSite=Lax. Cross-site POST/img/fetch arrive without the cookie; top-level GET links still carry it."),
    SAMESITE_NONE("none", false, false, false,
            "SameSite=None WITHOUT Secure. Modern browsers reject such a cookie, so you cannot even stay logged in."),
    SAMESITE_NONE_SECURE("none", true, false, false,
            "SameSite=None; Secure. Cookie is sent on every cross-site request (Chrome/Edge accept Secure cookies on http://localhost)."),
    SYNCHRONIZER_TOKEN("unset", false, true, false,
            "Per-session random token in a hidden field, verified by CsrfFilter on every non-GET request."),
    ORIGIN_CHECK("unset", false, false, true,
            "CsrfFilter rejects non-GET requests whose Origin (or Referer) is not this bank's origin."),
    TOKEN_AND_ORIGIN("unset", false, true, true,
            "Both the synchronizer token and the Origin/Referer check.");

    private final String sameSite;
    private final boolean secureCookie;
    private final boolean tokenCheck;
    private final boolean originCheck;
    private final String description;

    DefenceMode(String sameSite, boolean secureCookie, boolean tokenCheck, boolean originCheck, String description) {
        this.sameSite = sameSite;
        this.secureCookie = secureCookie;
        this.tokenCheck = tokenCheck;
        this.originCheck = originCheck;
        this.description = description;
    }

    public String getSameSite() {
        return sameSite;
    }

    public boolean isSecureCookie() {
        return secureCookie;
    }

    public boolean isTokenCheck() {
        return tokenCheck;
    }

    public boolean isOriginCheck() {
        return originCheck;
    }

    public String getDescription() {
        return description;
    }
}
