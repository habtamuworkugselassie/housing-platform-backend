package com.housingplatform.shared.seo;

import com.housingplatform.shared.dto.SeoEntry;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/**
 * Titles and descriptions of the fixed public pages (directory, marketplace sections, property
 * search...), English and, where it has been translated, Amharic. Keyed by the path without the
 * language prefix. A page with no Amharic entry has no Amharic edition: it is not offered to search
 * engines in Amharic and is not listed as one in the sitemap.
 */
public final class SeoCatalog {
    private SeoCatalog() {}

    private static final Map<String, SeoEntry> ENTRIES = build();

    private static void put(
            Map<String, SeoEntry> m, String key, String te, String de, String ta, String da) {
        m.put(key, new SeoEntry(te, de, ta, da));
    }

    private static Map<String, SeoEntry> build() {
        Map<String, SeoEntry> m = new LinkedHashMap<>();
        put(
                m,
                "directory",
                "Ethiopia Real Estate and Construction Business Directory - Ethio Build Connect",
                "Directory of verified developers, banks, insurers, contractors, architects, suppliers and finishing specialists in Ethiopia. Looking to buy or hire? Browse products, services and tenders in the marketplace.",
                "የቢዝነስ ማውጫ",
                "የተረጋገጡ ገንቢዎች፣ ባንኮች፣ ኢንሹራንሶች፣ ኮንትራክተሮች፣ አርኪቴክቶች፣ አቅራቢዎች እና የማጠናቀቂያ ባለሙያዎች ማውጫ። ምርቶችን፣ አገልግሎቶችን እና ጨረታዎችን በገበያው ውስጥ ያግኙ።");
        put(
                m,
                "directory/banks",
                "Banks and Financing Partners Directory in Ethiopia - Ethio Build Connect",
                "Directory of banks and financing partners for property and construction projects in Addis Ababa and across Ethiopia, with company profiles and contacts.",
                "የባንኮች ማውጫ",
                "ለንብረት እና ለግንባታ ፕሮጀክቶች የባንኮች እና የፋይናንስ አጋሮች ማውጫ።");
        put(
                m,
                "directory/insurance",
                "Insurance Companies Directory for Property and Construction - Ethio Build Connect",
                "Directory of insurance providers for real estate and construction cover in Ethiopia, with company profiles and contacts.",
                "የኢንሹራንስ ኩባንያዎች ማውጫ",
                "ለንብረት እና ለግንባታ የኢንሹራንስ አገልግሎት ሰጪዎች ማውጫ።");
        put(
                m,
                "directory/contractors",
                "Construction Contractors Directory in Ethiopia - Ethio Build Connect",
                "Directory of construction contractors for residential and commercial projects in Ethiopia. To request quotes or follow open tenders, use the marketplace.",
                "የኮንትራክተሮች ማውጫ",
                "በኢትዮጵያ የግንባታ ኮንትራክተሮች እና ተቋራጮች ማውጫ።");
        put(
                m,
                "directory/consultants-and-architects",
                "Consultants and Architects Directory in Ethiopia - Ethio Build Connect",
                "Directory of architects, engineers and consultants for design and project delivery in Ethiopia. Design services can be quoted in the marketplace.",
                "የአርኪቴክቶች እና ኮንሳልታንቶች ማውጫ",
                "በኢትዮጵያ የአርኪቴክቶች፣ መሐንዲሶች እና ኮንሳልታንቶች ማውጫ።");
        put(
                m,
                "directory/suppliers",
                "Construction Material Suppliers Directory in Ethiopia - Ethio Build Connect",
                "Directory of construction material suppliers in Addis Ababa and across Ethiopia. Compare their products and prices in the marketplace.",
                "የግንባታ ቁሳቁስ አቅራቢዎች ማውጫ",
                "በአዲስ አበባ እና በኢትዮጵያ የግንባታ ቁሳቁስ አቅራቢዎች ማውጫ።");
        put(
                m,
                "directory/finishing-work",
                "Finishing and Interior Contractors Directory in Ethiopia - Ethio Build Connect",
                "Directory of finishing contractors and interior specialists for homes and commercial spaces in Ethiopia.",
                "የማጠናቀቂያ ሥራ ተቋራጮች ማውጫ",
                "በኢትዮጵያ የማጠናቀቂያ ሥራ ተቋራጮች እና የውስጥ ማስዋቢያ ባለሙያዎች ማውጫ።");
        put(
                m,
                "marketplace",
                "Ethiopia Construction Marketplace: Products, Services, Real Estate - Ethio Build Connect",
                "Browse construction materials, equipment and professional services from verified Ethiopian suppliers, contractors and architects, beside the real estate marketplace.",
                "የግንባታ ገበያ፡ ምርቶች፣ አገልግሎቶች እና ጨረታዎች",
                "ከተረጋገጡ የኢትዮጵያ አቅራቢዎች፣ ኮንትራክተሮች እና አርኪቴክቶች የግንባታ ቁሳቁሶችን፣ መሣሪያዎችን እና የሙያ አገልግሎቶችን ያግኙ።");
        put(
                m,
                "marketplace/products",
                "Construction Materials and Products in Ethiopia - Ethio Build Connect",
                "Compare cement, steel, tiles, paint, plumbing and electrical products from verified suppliers in Addis Ababa and across Ethiopia. Prices, specifications and delivery areas.",
                "በኢትዮጵያ የግንባታ ቁሳቁሶች እና ምርቶች",
                "ከተረጋገጡ አቅራቢዎች ሲሚንቶ፣ ብረት፣ ሴራሚክ፣ ቀለም፣ የቧንቧ እና የኤሌክትሪክ ምርቶችን ያወዳድሩ። ዋጋዎች፣ ዝርዝር መግለጫዎች እና የማድረሻ አካባቢዎች።");
        put(
                m,
                "marketplace/services",
                "Construction and Design Services in Ethiopia - Ethio Build Connect",
                "Find contractors, architects, engineers, quantity surveyors and finishing specialists in Ethiopia. Request quotes and compare providers.",
                "በኢትዮጵያ የግንባታ እና የዲዛይን አገልግሎቶች",
                "ኮንትራክተሮችን፣ አርኪቴክቶችን፣ መሐንዲሶችን፣ የመጠን ቀያሾችን እና የማጠናቀቂያ ባለሙያዎችን ያግኙ። ዋጋ ይጠይቁ እና ያወዳድሩ።");
        put(
                m,
                "marketplace/tenders",
                "Construction Tenders in Ethiopia - Ethio Build Connect",
                "Open tenders from Ethiopian real-estate developers for structural, finishing, MEP and design works. Verified contractors and architects are invited automatically and bid online.",
                "በኢትዮጵያ የግንባታ ጨረታዎች",
                "ከኢትዮጵያ የሪል እስቴት ገንቢዎች ለግንባታ፣ ለማጠናቀቂያ፣ ለኤሌክትሮ-መካኒካል እና ለዲዛይን ሥራዎች የወጡ ክፍት ጨረታዎች። የተረጋገጡ ኮንትራክተሮች እና አርኪቴክቶች በመስመር ላይ ይጫረታሉ።");
        put(
                m,
                "real-estate",
                "Addis Ababa Real Estate Listings - Ethio Build Connect",
                "Browse Ethiopia property listings including houses, apartments, and betoch in Addis Ababa.",
                "በኢትዮጵያ ቀጣዩን ቤትዎን ይፈልጉ",
                "በአዲስ አበባ እና በሌሎች ከተማዎች ፈቃድ ካላቸው የሪል እስቴት ኩባንያዎች፣ ባንኮች እና ግንበኞች የተረጋገጡ ዝርዝሮችን ይፈልጉ።");
        put(
                m,
                "properties",
                "Property Listings Ethiopia - Houses, Betoch and Apartments",
                "Explore verified property listings in Ethiopia, including Addis Ababa houses and apartments.",
                "ንብረቶች እና ሕንፃዎች",
                "በአዲስ አበባ እና በሌሎች ከተማዎች ፈቃድ ካላቸው የሪል እስቴት ኩባንያዎች፣ ባንኮች እና ግንበኞች የተረጋገጡ ዝርዝሮችን ይፈልጉ።");
        put(
                m,
                "buildings",
                "Residential and Commercial Buildings in Ethiopia - Ethio Build Connect",
                "Browse buildings, developments, and multi-unit projects listed on Ethio Build Connect in Ethiopia.",
                "ሕንፃዎች",
                "በኢትዮጵያ የሚገኙ ሕንፃዎችን እና ፕሮጀክቶችን ይመልከቱ።");
        put(
                m,
                "register-visitor",
                "Register to Visit - Ethio Build Connect Expo 2027",
                "Free visitor registration for the Ethio Build Connect Expo, 9-13 January 2027 at the Addis International Convention Center. Get your QR entry badge by email.",
                "ለመጎብኘት ይመዝገቡ - ኢትዮ ቢልድ ኮኔክት ኤክስፖ 2027",
                "ለኢትዮ ቢልድ ኮኔክት ኤክስፖ (ጥር 01–05, 2019 ዓ.ም፣ አዲስ ዓለም አቀፍ ኮንቬንሽን ሴንተር) ነፃ የጎብኚ ምዝገባ። የQR መግቢያ ባጅዎን በኢሜይል ያግኙ።");
        put(
                m,
                "directory/developers",
                "Real Estate Developers Directory in Ethiopia - Ethio Build Connect",
                "Directory of approved real estate developers in Ethiopia building apartments, villas and mixed-use projects, with their listings and expo partners.",
                "የሪል እስቴት ገንቢዎች ማውጫ",
                "በኢትዮጵያ አፓርትመንቶችን፣ ቪላዎችን እና ሁለገብ ፕሮጀክቶችን የሚገነቡ የተፈቀደላቸው የሪል እስቴት ገንቢዎች ማውጫ።");
        put(
                m,
                "directory/media",
                "Media and Marketing Partners Directory - Ethio Build Connect",
                "Directory of media companies and marketing partners promoting real estate, construction and the Ethio Build Connect Expo in Ethiopia.",
                "የሚዲያ እና የማስታወቂያ አጋሮች ማውጫ",
                "ሪል እስቴትን፣ ግንባታን እና የኢትዮ ቢልድ ኮኔክት ኤክስፖን የሚያስተዋውቁ የሚዲያ ድርጅቶች እና የማስታወቂያ አጋሮች ማውጫ።");
        return java.util.Collections.unmodifiableMap(m);
    }

    /**
     * The entry for a path without leading slash or language prefix, e.g. {@code directory/banks}.
     */
    public static Optional<SeoEntry> find(String key) {
        return Optional.ofNullable(ENTRIES.get(key));
    }

    public static Map<String, SeoEntry> all() {
        return ENTRIES;
    }
}
