package app.relentless.user;

import app.relentless.common.persistence.AbstractEntity;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Table;
import java.math.BigDecimal;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.util.UUID;

/** An account and its basic profile (FR-ACC-04). */
@Entity
@Table(name = "app_user")
public class AppUser extends AbstractEntity {

    /** Always stored lower-case; see {@link Emails#normalize(String)}. */
    @Column(nullable = false)
    private String email;

    /** Only on accounts made before Google sign-in that aren't linked yet. */
    private String passwordHash;

    /** The Google account's stable id (the ID token's {@code sub}), once linked. */
    private String googleSubject;

    /** The Apple account's stable id (the ID token's {@code sub}), once linked (FR-IOS-02). */
    private String appleSubject;

    /**
     * Apple's refresh token, sealed by the server's key ({@code ServerSealer}), kept only to revoke
     * it when the account is deleted.
     */
    private byte[] appleRefreshToken;

    /** The Microsoft account's stable id ({@code tid/oid}), once linked (D59). */
    private String microsoftSubject;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private UserStatus status;

    private String preferredName;

    @Column(nullable = false)
    private String timezone;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private Units units;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DayOfWeek weekStart;

    private LocalDate dob;

    @Enumerated(EnumType.STRING)
    private Sex sex;

    private BigDecimal heightCm;

    protected AppUser() {}

    /** A new account that signs in with Google. */
    public AppUser(UUID id, String email, String googleSubject, String timezone, Units units, DayOfWeek weekStart) {
        super(id);
        this.email = email;
        this.googleSubject = googleSubject;
        this.status = UserStatus.ACTIVE;
        this.timezone = timezone;
        this.units = units;
        this.weekStart = weekStart;
    }

    public boolean isActive() {
        return status == UserStatus.ACTIVE;
    }

    public String getEmail() {
        return email;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public void changePasswordHash(String passwordHash) {
        this.passwordHash = passwordHash;
    }

    public String getGoogleSubject() {
        return googleSubject;
    }

    /** A new account that signs in with Apple (FR-IOS-02). */
    public static AppUser withApple(
            UUID id, String email, String appleSubject, String timezone, Units units, DayOfWeek weekStart) {
        AppUser user = new AppUser(id, email, null, timezone, units, weekStart);
        user.appleSubject = appleSubject;
        return user;
    }

    public String getAppleSubject() {
        return appleSubject;
    }

    /** Binds the account to an Apple account. Like Google, it ends the password. */
    public void linkApple(String appleSubject) {
        this.appleSubject = appleSubject;
        this.passwordHash = null;
    }

    /** A new account that signs in with Microsoft (D59). */
    public static AppUser withMicrosoft(
            UUID id, String email, String microsoftSubject, String timezone, Units units, DayOfWeek weekStart) {
        AppUser user = new AppUser(id, email, null, timezone, units, weekStart);
        user.microsoftSubject = microsoftSubject;
        return user;
    }

    public String getMicrosoftSubject() {
        return microsoftSubject;
    }

    /** Binds the account to a Microsoft account. Like Google, it ends the password. */
    public void linkMicrosoft(String microsoftSubject) {
        this.microsoftSubject = microsoftSubject;
        this.passwordHash = null;
    }

    public byte[] getAppleRefreshToken() {
        return appleRefreshToken == null ? null : appleRefreshToken.clone();
    }

    public void setAppleRefreshToken(byte[] sealed) {
        this.appleRefreshToken = sealed == null ? null : sealed.clone();
    }

    /** Binds the account to a Google account, which from then on is the only way in. */
    public void linkGoogle(String googleSubject) {
        this.googleSubject = googleSubject;
        this.passwordHash = null;
    }

    public UserStatus getStatus() {
        return status;
    }

    public String getPreferredName() {
        return preferredName;
    }

    public void setPreferredName(String preferredName) {
        this.preferredName = preferredName;
    }

    public String getTimezone() {
        return timezone;
    }

    public void setTimezone(String timezone) {
        this.timezone = timezone;
    }

    public Units getUnits() {
        return units;
    }

    public void setUnits(Units units) {
        this.units = units;
    }

    public DayOfWeek getWeekStart() {
        return weekStart;
    }

    public void setWeekStart(DayOfWeek weekStart) {
        this.weekStart = weekStart;
    }

    public LocalDate getDob() {
        return dob;
    }

    public void setDob(LocalDate dob) {
        this.dob = dob;
    }

    public Sex getSex() {
        return sex;
    }

    public void setSex(Sex sex) {
        this.sex = sex;
    }

    public BigDecimal getHeightCm() {
        return heightCm;
    }

    public void setHeightCm(BigDecimal heightCm) {
        this.heightCm = heightCm;
    }
}
