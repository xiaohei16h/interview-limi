package com.example.logistics.provider;

/**
 * Authoritative registry of {@code logistics_channel.id} values claimed by built-in providers.
 *
 * <p>Each {@link LogisticsProvider#defaultChannels()} must declare a {@link ChannelSeed} whose
 * {@code id} is globally unique — {@link LogisticsChannelInitializer} fails startup on
 * duplicates. This class is the code-side source of truth for that registry; the
 * {@code provider/AGENTS.md} table mirrors it for humans.
 *
 * <p><b>How to add a carrier.</b>
 * <ol>
 *   <li>Add a {@code public static final long YOUR_CARRIER = ...;} constant here (the next free
 *       integer above the last existing one).</li>
 *   <li>Reference it from your provider class: {@code public static final long CHANNEL_ID =
 *       LogisticsChannelIds.YOUR_CARRIER;}.</li>
 *   <li>Update the table in {@code provider/AGENTS.md}.</li>
 * </ol>
 *
 * <p>If a copy-paste mistake reuses an id, the initializer fails startup with both offending
 * provider codes named — there is no silent shadowing.
 */
public final class LogisticsChannelIds {

    /** CHINA_POST — pattern A, pre-seeded pool (hand-written reference). */
    public static final long CHINA_POST = 1L;

    /** USPS — pattern B, locally-generated registry (hand-written reference). */
    public static final long USPS = 2L;

    /** DHL — pattern C, HTTP-backed registry (hand-written reference). */
    public static final long DHL = 3L;

    /** FEDEX — pattern C, HTTP-backed registry, multi-region (hand-written reference). */
    public static final long FEDEX = 4L;

    // To claim id 5, 6, ... declare a new constant above this line and reference it from
    // your provider's CHANNEL_ID. Keep this file in sync with provider/AGENTS.md.

    /** ARAMEX — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long ARAMEX = 5L;

    /** YTO — pattern B, scaffolded by scripts/new-provider.sh. */
    public static final long YTO = 6L;

    /** JT — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long JT = 7L;

    /** UPS — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long UPS = 8L;

    /** SF_EXPRESS — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long SF_EXPRESS = 9L;

    /** EMS — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long EMS = 10L;

    /** YAMATO — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long YAMATO = 11L;

    /** ROYAL_MAIL — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long ROYAL_MAIL = 12L;

    /** CANADA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CANADA_POST = 13L;

    /** DPD — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long DPD = 14L;

    /** AUSTRALIA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long AUSTRALIA_POST = 15L;

    /** CAINIAO — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long CAINIAO = 16L;

    /** INDIA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long INDIA_POST = 17L;

    /** CORREIOS — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREIOS = 18L;

    /** POSTNORD — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POSTNORD = 19L;

    /** GLS — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long GLS = 20L;

    /** SINGAPORE_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SINGAPORE_POST = 21L;

    /** AMAZON_LOGISTICS — pattern B, scaffolded by scripts/new-provider.sh. */
    public static final long AMAZON_LOGISTICS = 22L;

    /** POCHTA_RUSSIA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POCHTA_RUSSIA = 23L;

    /** SAPO — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SAPO = 24L;

    /** NZ_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long NZ_POST = 25L;

    /** CJ_LOGISTICS — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long CJ_LOGISTICS = 26L;

    /** HK_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long HK_POST = 27L;

    /** SEPOMEX — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SEPOMEX = 28L;

    /** ISRAEL_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long ISRAEL_POST = 29L;

    /** POS_INDONESIA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POS_INDONESIA = 30L;

    /** THAILAND_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long THAILAND_POST = 31L;

    /** VIETNAM_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long VIETNAM_POST = 32L;

    /** EGYPT_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long EGYPT_POST = 33L;

    /** SAUDI_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SAUDI_POST = 34L;

    /** JAPAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long JAPAN_POST = 35L;

    /** KOREA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long KOREA_POST = 36L;

    /** AN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long AN_POST = 37L;

    /** PAKISTAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long PAKISTAN_POST = 38L;

    /** POLISH_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POLISH_POST = 39L;

    /** POSTE_ITALIANE — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POSTE_ITALIANE = 40L;

    /** LA_POSTE — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long LA_POSTE = 41L;

    /** EVRI — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long EVRI = 42L;

    /** CORREOS_ESPANA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREOS_ESPANA = 43L;

    /** CORREOS_CHILE — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREOS_CHILE = 44L;

    /** NIPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long NIPOST = 45L;

    /** PHILPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long PHILPOST = 46L;

    /** SWISS_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SWISS_POST = 47L;

    /** CORREO_ARGENTINO — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREO_ARGENTINO = 48L;

    /** BANGLADESH_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BANGLADESH_POST = 49L;

    /** KENYA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long KENYA_POST = 50L;

    /** ELTA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long ELTA = 51L;

    /** FOURPX — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long FOURPX = 52L;

    /** CZECH_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CZECH_POST = 53L;

    /** COLOMBIA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long COLOMBIA_POST = 54L;

    /** MAGYAR_POSTA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long MAGYAR_POSTA = 55L;

    /** POST_NL — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POST_NL = 56L;

    /** POSTA_ROMANA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POSTA_ROMANA = 57L;

    /** SERPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SERPOST = 58L;

    /** SRI_LANKA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SRI_LANKA_POST = 59L;

    /** AUSTRIAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long AUSTRIAN_POST = 60L;

    /** CTT — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CTT = 61L;

    /** MONGOL_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long MONGOL_POST = 62L;

    /** IPOSTEL — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long IPOSTEL = 63L;

    /** BPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BPOST = 64L;

    /** CAMBODIA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CAMBODIA_POST = 65L;

    /** MYANMAR_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long MYANMAR_POST = 66L;

    /** LAOS_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long LAOS_POST = 67L;

    /** NEPAL_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long NEPAL_POST = 68L;

    /** GHANA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long GHANA_POST = 69L;

    /** LA_POSTE_SENEGAL — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long LA_POSTE_SENEGAL = 70L;

    /** POSTE_MAROC — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long POSTE_MAROC = 71L;

    /** ETHIOPIA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long ETHIOPIA_POST = 72L;

    /** FIJI_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long FIJI_POST = 73L;

    /** BHUTAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BHUTAN_POST = 74L;

    /** EMPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long EMPOST = 75L;

    /** LA_POSTE_TUNISIENNE — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long LA_POSTE_TUNISIENNE = 76L;

    /** ICELAND_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long ICELAND_POST = 77L;

    /** CORREOS_CUBA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREOS_CUBA = 78L;

    /** JAMAICA_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long JAMAICA_POST = 79L;

    /** PNG_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long PNG_POST = 80L;

    /** IRAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long IRAN_POST = 81L;

    /** KAZPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long KAZPOST = 82L;

    /** PTT — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long PTT = 83L;

    /** AZERPOST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long AZERPOST = 84L;

    /** INPOSDOM — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long INPOSDOM = 85L;

    /** JORDAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long JORDAN_POST = 86L;

    /** CORREOS_BOLIVIA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREOS_BOLIVIA = 87L;

    /** CORREO_URUGUAYO — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CORREO_URUGUAYO = 88L;

    /** CROATIAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long CROATIAN_POST = 89L;

    /** BULGARIAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BULGARIAN_POST = 90L;

    /** SLOVAK_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SLOVAK_POST = 91L;

    /** SLOVENIAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long SLOVENIAN_POST = 92L;

    /** OMNIVA — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long OMNIVA = 93L;

    /** MAURITIUS_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long MAURITIUS_POST = 94L;

    /** TT_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long TT_POST = 95L;

    /** BRUNEI_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BRUNEI_POST = 96L;

    /** BAHRAIN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long BAHRAIN_POST = 97L;

    /** Q_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long Q_POST = 98L;

    /** OMAN_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long OMAN_POST = 99L;

    /** KUWAIT_POST — pattern A, scaffolded by scripts/new-provider.sh. */
    public static final long KUWAIT_POST = 100L;

    /** LIMI — pattern C, scaffolded by scripts/new-provider.sh. */
    public static final long LIMI = 101L;

    private LogisticsChannelIds() {
    }
}
