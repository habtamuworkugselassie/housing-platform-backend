package com.housingplatform.market.service;

import com.housingplatform.market.dto.MarketDtos.AttributeDef;
import java.util.List;

/**
 * The initial category tree. Materials categories migrated from supplier subcategories are enriched
 * with a schema here when their slug matches; everything else is created on first start. Admins can
 * edit any of it afterwards; the seed never overwrites an edited row.
 */
public final class MarketSeedData {
    private MarketSeedData() {}

    public record Cat(
            String slug,
            String nameEn,
            String nameAm,
            String kind,
            String orgTypes,
            String baseUnit,
            boolean tenderable,
            List<AttributeDef> attrs) {}

    public record Group(
            String slug,
            String nameEn,
            String nameAm,
            String kind,
            String orgTypes,
            List<Cat> cats) {}

    private static AttributeDef num(String key, String en, String am, String unit, boolean filter) {
        return AttributeDef.builder()
                .key(key)
                .labelEn(en)
                .labelAm(am)
                .type(AttributeDef.Type.NUMBER)
                .unit(unit)
                .comparable(true)
                .filterable(filter)
                .build();
    }

    private static AttributeDef en(String key, String en, String am, List<String> options) {
        return AttributeDef.builder()
                .key(key)
                .labelEn(en)
                .labelAm(am)
                .type(AttributeDef.Type.ENUM)
                .options(options)
                .comparable(true)
                .filterable(true)
                .build();
    }

    private static AttributeDef txt(String key, String en, String am) {
        return AttributeDef.builder()
                .key(key)
                .labelEn(en)
                .labelAm(am)
                .type(AttributeDef.Type.TEXT)
                .comparable(true)
                .filterable(false)
                .build();
    }

    private static AttributeDef bool(String key, String en, String am) {
        return AttributeDef.builder()
                .key(key)
                .labelEn(en)
                .labelAm(am)
                .type(AttributeDef.Type.BOOLEAN)
                .comparable(true)
                .filterable(true)
                .build();
    }

    private static final String SUP = "SUPPLIER";
    private static final String BUILDERS = "CONTRACTOR,FINISHING_CONTRACTOR";
    private static final String PRO = "CONSULTANT_ARCHITECT";

    public static final List<Group> GROUPS =
            List.of(
                    new Group(
                            "materials",
                            "Construction materials",
                            "የግንባታ ቁሳቁሶች",
                            "PRODUCT",
                            SUP,
                            List.of(
                                    new Cat(
                                            "materials-cement",
                                            "Cement",
                                            "ሲሚንቶ",
                                            "PRODUCT",
                                            SUP,
                                            "bag",
                                            false,
                                            List.of(
                                                    en(
                                                            "grade",
                                                            "Grade",
                                                            "ደረጃ",
                                                            List.of(
                                                                    "32.5N", "32.5R", "42.5N",
                                                                    "42.5R", "52.5N")),
                                                    num(
                                                            "bagWeightKg",
                                                            "Bag weight",
                                                            "የከረጢት ክብደት",
                                                            "kg",
                                                            true),
                                                    en(
                                                            "type",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of("OPC", "PPC", "PLC")),
                                                    txt("brand", "Brand", "ብራንድ"))),
                                    new Cat(
                                            "materials-steel",
                                            "Steel and rebar",
                                            "ብረትና ሪባር",
                                            "PRODUCT",
                                            SUP,
                                            "ton",
                                            false,
                                            List.of(
                                                    num(
                                                            "diameterMm",
                                                            "Diameter",
                                                            "ዲያሜትር",
                                                            "mm",
                                                            true),
                                                    en(
                                                            "gradeSteel",
                                                            "Grade",
                                                            "ደረጃ",
                                                            List.of(
                                                                    "B400",
                                                                    "B500",
                                                                    "Grade 60",
                                                                    "Grade 40")),
                                                    num(
                                                            "lengthM",
                                                            "Bar length",
                                                            "የብረት ርዝመት",
                                                            "m",
                                                            false),
                                                    en(
                                                            "finish",
                                                            "Finish",
                                                            "አጨራረስ",
                                                            List.of(
                                                                    "Deformed",
                                                                    "Plain",
                                                                    "Galvanised")))),
                                    new Cat(
                                            "materials-aggregates",
                                            "Sand, gravel and aggregates",
                                            "አሸዋ፣ ጠጠርና ድንጋይ",
                                            "PRODUCT",
                                            SUP,
                                            "m3",
                                            false,
                                            List.of(
                                                    en(
                                                            "aggType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "River sand",
                                                                    "Crushed sand",
                                                                    "Gravel 01",
                                                                    "Gravel 02",
                                                                    "Masonry stone",
                                                                    "Selected fill")),
                                                    num("sizeMm", "Size", "መጠን", "mm", true))),
                                    new Cat(
                                            "materials-blocks",
                                            "Blocks and bricks",
                                            "ብሎኬትና ጡብ",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    en(
                                                            "blockType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "HCB 10",
                                                                    "HCB 15",
                                                                    "HCB 20",
                                                                    "Solid block",
                                                                    "Clay brick",
                                                                    "AAC block")),
                                                    txt("dimensions", "Dimensions", "ልኬት"),
                                                    num(
                                                            "strengthMpa",
                                                            "Compressive strength",
                                                            "የመጨመቅ ጥንካሬ",
                                                            "MPa",
                                                            false))),
                                    new Cat(
                                            "materials-timber",
                                            "Timber and formwork",
                                            "እንጨትና ፎርምወርክ",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    en(
                                                            "timberType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "Eucalyptus pole",
                                                                    "Sawn timber",
                                                                    "Plywood",
                                                                    "Formwork panel",
                                                                    "Scaffold board")),
                                                    txt("dimensions", "Dimensions", "ልኬት"))),
                                    new Cat(
                                            "materials-roofing",
                                            "Roofing",
                                            "የጣሪያ ቁሳቁስ",
                                            "PRODUCT",
                                            SUP,
                                            "m2",
                                            false,
                                            List.of(
                                                    en(
                                                            "roofType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "Corrugated sheet",
                                                                    "Tile sheet",
                                                                    "Clay tile",
                                                                    "Stone-coated",
                                                                    "Polycarbonate")),
                                                    num("gaugeMm", "Thickness", "ውፍረት", "mm", true),
                                                    txt("colour", "Colour", "ቀለም"))),
                                    new Cat(
                                            "materials-tiles",
                                            "Tiles and finishes",
                                            "ሰራሚክና የወለል አጨራረስ",
                                            "PRODUCT",
                                            SUP,
                                            "m2",
                                            false,
                                            List.of(
                                                    en(
                                                            "tileType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "Ceramic",
                                                                    "Porcelain",
                                                                    "Marble",
                                                                    "Granite",
                                                                    "Terrazzo",
                                                                    "Laminate",
                                                                    "Vinyl")),
                                                    txt("size", "Size", "መጠን"),
                                                    en(
                                                            "use",
                                                            "Use",
                                                            "አገልግሎት",
                                                            List.of("Floor", "Wall", "Outdoor")))),
                                    new Cat(
                                            "materials-paint",
                                            "Paint and coatings",
                                            "ቀለምና ኮቲንግ",
                                            "PRODUCT",
                                            SUP,
                                            "litre",
                                            false,
                                            List.of(
                                                    en(
                                                            "paintType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "Emulsion",
                                                                    "Enamel",
                                                                    "Primer",
                                                                    "Weather shield",
                                                                    "Texture",
                                                                    "Epoxy")),
                                                    num(
                                                            "packLitre",
                                                            "Pack size",
                                                            "የማሸጊያ መጠን",
                                                            "litre",
                                                            true),
                                                    txt("brand", "Brand", "ብራንድ"))),
                                    new Cat(
                                            "materials-plumbing",
                                            "Plumbing and sanitary",
                                            "የቧንቧና ሳኒታሪ",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    en(
                                                            "plumbType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "PPR pipe",
                                                                    "HDPE pipe",
                                                                    "PVC pipe",
                                                                    "Fittings",
                                                                    "Water tank",
                                                                    "Toilet",
                                                                    "Basin",
                                                                    "Shower",
                                                                    "Mixer")),
                                                    txt("size", "Size", "መጠን"),
                                                    txt("brand", "Brand", "ብራንድ"))),
                                    new Cat(
                                            "materials-electrical",
                                            "Electrical",
                                            "የኤሌክትሪክ ቁሳቁስ",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    en(
                                                            "elecType",
                                                            "Type",
                                                            "ዓይነት",
                                                            List.of(
                                                                    "Cable",
                                                                    "Conduit",
                                                                    "Switch and socket",
                                                                    "Distribution board",
                                                                    "Breaker",
                                                                    "Lighting",
                                                                    "Solar")),
                                                    txt("rating", "Rating", "አቅም"),
                                                    txt("brand", "Brand", "ብራንድ"))),
                                    new Cat(
                                            "materials-doors-windows",
                                            "Doors, windows and glass",
                                            "በር፣ መስኮትና መስታወት",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    en(
                                                            "material",
                                                            "Material",
                                                            "ቁሳቁስ",
                                                            List.of(
                                                                    "Aluminium",
                                                                    "Steel",
                                                                    "Wood",
                                                                    "uPVC",
                                                                    "Glass")),
                                                    txt("dimensions", "Dimensions", "ልኬት"),
                                                    bool("glazed", "Double glazed", "ድርብ መስታወት"))),
                                    new Cat(
                                            "materials-other",
                                            "Other materials",
                                            "ሌሎች ቁሳቁሶች",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(txt("spec", "Specification", "ዝርዝር"))))),
                    new Group(
                            "equipment",
                            "Equipment and machinery",
                            "መሣሪያዎችና ማሽነሪ",
                            "PRODUCT",
                            SUP + "," + BUILDERS,
                            List.of(
                                    new Cat(
                                            "equipment-hire",
                                            "Equipment hire",
                                            "የመሣሪያ ኪራይ",
                                            "SERVICE",
                                            SUP + "," + BUILDERS,
                                            "day",
                                            false,
                                            List.of(
                                                    en(
                                                            "equipType",
                                                            "Equipment",
                                                            "መሣሪያ",
                                                            List.of(
                                                                    "Excavator",
                                                                    "Loader",
                                                                    "Crane",
                                                                    "Concrete mixer",
                                                                    "Pump",
                                                                    "Scaffolding",
                                                                    "Generator",
                                                                    "Truck")),
                                                    bool(
                                                            "withOperator",
                                                            "With operator",
                                                            "ከኦፕሬተር ጋር"))),
                                    new Cat(
                                            "equipment-sale",
                                            "Equipment for sale",
                                            "ለሽያጭ የቀረቡ መሣሪያዎች",
                                            "PRODUCT",
                                            SUP,
                                            "piece",
                                            false,
                                            List.of(
                                                    txt("model", "Model", "ሞዴል"),
                                                    num("yearMade", "Year", "ዓ.ም", null, false),
                                                    en(
                                                            "condition",
                                                            "Condition",
                                                            "ሁኔታ",
                                                            List.of("New", "Used")))))),
                    new Group(
                            "construction-services",
                            "Construction services",
                            "የግንባታ አገልግሎቶች",
                            "SERVICE",
                            BUILDERS,
                            List.of(
                                    new Cat(
                                            "services-general-contracting",
                                            "General contracting",
                                            "አጠቃላይ ኮንትራክተር",
                                            "SERVICE",
                                            "CONTRACTOR",
                                            "project",
                                            true,
                                            List.of(
                                                    en(
                                                            "gradeLicence",
                                                            "Contractor grade",
                                                            "የኮንትራክተር ደረጃ",
                                                            List.of(
                                                                    "GC1", "GC2", "GC3", "GC4",
                                                                    "GC5", "GC6", "BC1", "BC2",
                                                                    "BC3", "BC4", "BC5", "BC6")),
                                                    num(
                                                            "yearsExperience",
                                                            "Years of experience",
                                                            "የልምድ ዓመታት",
                                                            "years",
                                                            false),
                                                    txt(
                                                            "regions",
                                                            "Regions covered",
                                                            "የሚሸፍኑ ክልሎች"))),
                                    new Cat(
                                            "services-structural",
                                            "Structural and civil works",
                                            "የመዋቅርና ሲቪል ሥራ",
                                            "SERVICE",
                                            "CONTRACTOR",
                                            "m2",
                                            true,
                                            List.of(
                                                    num(
                                                            "yearsExperience",
                                                            "Years of experience",
                                                            "የልምድ ዓመታት",
                                                            "years",
                                                            false))),
                                    new Cat(
                                            "services-mep",
                                            "Electrical, plumbing and mechanical",
                                            "ኤሌክትሪክ፣ ቧንቧና ሜካኒካል",
                                            "SERVICE",
                                            BUILDERS,
                                            "project",
                                            true,
                                            List.of(
                                                    en(
                                                            "mepScope",
                                                            "Scope",
                                                            "ወሰን",
                                                            List.of(
                                                                    "Electrical",
                                                                    "Plumbing",
                                                                    "HVAC",
                                                                    "Fire systems",
                                                                    "Lifts",
                                                                    "Solar")))),
                                    new Cat(
                                            "services-finishing",
                                            "Finishing works",
                                            "የማጠናቀቂያ ሥራዎች",
                                            "SERVICE",
                                            BUILDERS,
                                            "m2",
                                            true,
                                            List.of(
                                                    en(
                                                            "finishScope",
                                                            "Scope",
                                                            "ወሰን",
                                                            List.of(
                                                                    "Tiling",
                                                                    "Painting",
                                                                    "Gypsum and ceilings",
                                                                    "Aluminium and glass",
                                                                    "Carpentry",
                                                                    "Kitchens",
                                                                    "Flooring")))),
                                    new Cat(
                                            "services-landscaping",
                                            "Landscaping and external works",
                                            "የመሬት አቀማመጥና ውጫዊ ሥራ",
                                            "SERVICE",
                                            BUILDERS,
                                            "m2",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-demolition",
                                            "Demolition and earthworks",
                                            "ማፍረስና የመሬት ሥራ",
                                            "SERVICE",
                                            BUILDERS,
                                            "m3",
                                            true,
                                            List.of()))),
                    new Group(
                            "professional-services",
                            "Design and professional services",
                            "ዲዛይንና ሙያዊ አገልግሎቶች",
                            "SERVICE",
                            PRO,
                            List.of(
                                    new Cat(
                                            "services-architectural-design",
                                            "Architectural design",
                                            "የአርክቴክቸር ዲዛይን",
                                            "SERVICE",
                                            PRO,
                                            "project",
                                            true,
                                            List.of(
                                                    en(
                                                            "buildingTypes",
                                                            "Building types",
                                                            "የህንፃ ዓይነቶች",
                                                            List.of(
                                                                    "Residential",
                                                                    "Apartment",
                                                                    "Commercial",
                                                                    "Mixed use",
                                                                    "Industrial",
                                                                    "Hospitality")),
                                                    num(
                                                            "yearsExperience",
                                                            "Years of experience",
                                                            "የልምድ ዓመታት",
                                                            "years",
                                                            false))),
                                    new Cat(
                                            "services-structural-engineering",
                                            "Structural engineering",
                                            "የመዋቅር ምህንድስና",
                                            "SERVICE",
                                            PRO,
                                            "project",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-quantity-surveying",
                                            "Quantity surveying and cost planning",
                                            "የመጠን ቅየሳና የወጪ እቅድ",
                                            "SERVICE",
                                            PRO,
                                            "project",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-project-management",
                                            "Project management and supervision",
                                            "የፕሮጀክት አስተዳደርና ቁጥጥር",
                                            "SERVICE",
                                            PRO + ",CONTRACTOR",
                                            "project",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-surveying",
                                            "Land surveying and soil tests",
                                            "የመሬት ቅየሳና የአፈር ምርመራ",
                                            "SERVICE",
                                            PRO,
                                            "project",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-interior-design",
                                            "Interior design",
                                            "የውስጥ ዲዛይን",
                                            "SERVICE",
                                            PRO + ",FINISHING_CONTRACTOR",
                                            "m2",
                                            true,
                                            List.of()),
                                    new Cat(
                                            "services-legal-permits",
                                            "Legal, permits and valuation",
                                            "ሕግ፣ ፈቃድና ግምት",
                                            "SERVICE",
                                            PRO + ",REAL_ESTATE_COMPANY",
                                            "project",
                                            false,
                                            List.of()))),
                    new Group(
                            "property-services",
                            "Property and related services",
                            "የንብረትና ተያያዥ አገልግሎቶች",
                            "SERVICE",
                            "REAL_ESTATE_COMPANY,DEVELOPER,INSURANCE,MEDIA_COMPANY",
                            List.of(
                                    new Cat(
                                            "services-property-management",
                                            "Property management",
                                            "የንብረት አስተዳደር",
                                            "SERVICE",
                                            "REAL_ESTATE_COMPANY,DEVELOPER",
                                            "month",
                                            false,
                                            List.of()),
                                    new Cat(
                                            "services-insurance",
                                            "Construction and property insurance",
                                            "የግንባታና የንብረት ኢንሹራንስ",
                                            "SERVICE",
                                            "INSURANCE",
                                            "project",
                                            false,
                                            List.of(
                                                    en(
                                                            "cover",
                                                            "Cover",
                                                            "ሽፋን",
                                                            List.of(
                                                                    "Contractor all risks",
                                                                    "Property",
                                                                    "Fire",
                                                                    "Liability",
                                                                    "Workers")))),
                                    new Cat(
                                            "services-media",
                                            "Marketing and media production",
                                            "ማርኬቲንግና የሚዲያ ፕሮዳክሽን",
                                            "SERVICE",
                                            "MEDIA_COMPANY",
                                            "project",
                                            false,
                                            List.of()))));
}
