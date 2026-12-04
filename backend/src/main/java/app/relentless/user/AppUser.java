package app.relentless.user;

import app.relentless.common.crypto.SealedValues;
import app.relentless.common.crypto.ValueChecks;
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

    /** Gym weights' default unit (FR-TRN-49): an exercise without its own uses it. */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightUnit gymWeightUnit = WeightUnit.KG;

    /** Body weight's unit (FR-MEAS-02). */
    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private WeightUnit bodyWeightUnit = WeightUnit.KG;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false)
    private DayOfWeek weekStart;

    // Date of birth, sex and height are health data (SPEC FR-KEY-01), encrypted with the account's
    // key. They're opened on demand, not on load, because sign-in loads the account before any key
    // is unlocked.

    static final String DOB = "app_user.dob";
    static final String SEX = "app_user.sex";
    static final String HEIGHT_CM = "app_user.height_cm";

    private byte[] dob;

    private byte[] sex;

    @Column(name = "height_cm")
    private byte[] heightCm;

    /** A shared account of made-up data, opened from the sign-in screen (FR-ACC-12). */
    @Column(nullable = false)
    private boolean demo;

    protected AppUser() {}

    /** A new demo account: no email of its own, and no way in but the demo sign-in. */
    public static AppUser demo(UUID id, String timezone, Units units, DayOfWeek weekStart) {
        AppUser user = new AppUser(id, "demo-" + id + "@demo.invalid", null, timezone, units, weekStart);
        user.demo = true;
        return user;
    }

    /** A new account that signs in with Google. */
    public AppUser(UUID id, String email, String googleSubject, String timezone, Units units, DayOfWeek weekStart) {
        super(id);
        this.email = email;
        this.googleSubject = googleSubject;
        this.status = UserStatus.ACTIVE;
        this.timezone = timezone;
        this.units = units;
        this.gymWeightUnit = WeightUnit.of(units);
        this.bodyWeightUnit = WeightUnit.of(units);
        this.weekStart = weekStart;
    }

    public boolean isDemo() {
        return demo;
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

    public WeightUnit getGymWeightUnit() {
        return gymWeightUnit;
    }

    public void setGymWeightUnit(WeightUnit gymWeightUnit) {
        this.gymWeightUnit = gymWeightUnit;
    }

    public WeightUnit getBodyWeightUnit() {
        return bodyWeightUnit;
    }

    public void setBodyWeightUnit(WeightUnit bodyWeightUnit) {
        this.bodyWeightUnit = bodyWeightUnit;
    }

    public DayOfWeek getWeekStart() {
        return weekStart;
    }

    public void setWeekStart(DayOfWeek weekStart) {
        this.weekStart = weekStart;
    }

    /** In a transaction bound to this account, like every opened value. */
    public LocalDate getDob(SealedValues sealed) {
        return sealed.date(getId(), DOB, dob);
    }

    public void setDob(SealedValues sealed, LocalDate dob) {
        this.dob = dob == null ? null : sealed.seal(getId(), DOB, dob.toString());
    }

    public Sex getSex(SealedValues sealed) {
        String stored = sealed.text(getId(), SEX, sex);
        return stored == null ? null : Sex.valueOf(stored);
    }

    public void setSex(SealedValues sealed, Sex sex) {
        this.sex = sex == null ? null : sealed.seal(getId(), SEX, sex.name());
    }

    public BigDecimal getHeightCm(SealedValues sealed) {
        return sealed.decimal(getId(), HEIGHT_CM, heightCm);
    }

    public void setHeightCm(SealedValues sealed, BigDecimal heightCm) {
        ValueChecks.between("height", heightCm, 50, 272);
        this.heightCm = heightCm == null
                ? null
                : sealed.seal(
                        getId(), HEIGHT_CM, ValueChecks.scaled(heightCm, 1).toPlainString());
    }
}
