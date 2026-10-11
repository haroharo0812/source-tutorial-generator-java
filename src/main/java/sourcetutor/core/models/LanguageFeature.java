package sourcetutor.core.models;

/**
 * 版ごとの機能 1 件（m_language_feature 1 行）。
 * JEP（JDK の版 + JEP 番号と題名）、JDK のリリース、仕様書の版、Maven の最新版をここに持つ。
 */
public final class LanguageFeature {
    public int languageFeatureId;
    public DefinitionTech tech = DefinitionTech.JEP;
    /** 版（JDK の版。Maven は "latest"）。 */
    public String version = "";
    public String versionLabel;
    /** 機能名（JEP なら「JEP 395: Records」、Maven なら groupId:artifactId）。 */
    public String featureName = "";
    public String description;
    public String docUrl;
    /** 結びつけた語（JEP なら JavaFeature の名前を ; 区切り、Maven なら最新の版）。 */
    public String keywords;
    public String sourceKey = "";

    public LanguageFeature() { }

    public LanguageFeature(DefinitionTech tech, String version, String versionLabel, String featureName,
                           String description, String docUrl, String keywords, String sourceKey) {
        this.tech = tech;
        this.version = version;
        this.versionLabel = versionLabel;
        this.featureName = featureName;
        this.description = description;
        this.docUrl = docUrl;
        this.keywords = keywords;
        this.sourceKey = sourceKey;
    }

    /** 一意キー（技術 + 版 + 機能名）。 */
    public String key() {
        return tech.name() + "|" + version + "|" + featureName;
    }

    @Override
    public String toString() {
        return tech.label() + " " + version + " " + featureName;
    }
}
