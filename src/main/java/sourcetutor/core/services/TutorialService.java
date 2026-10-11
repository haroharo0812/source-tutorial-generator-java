package sourcetutor.core.services;

import sourcetutor.core.definitions.DefinitionCatalog;
import sourcetutor.core.generation.ItemTemplateResolver;
import sourcetutor.core.generation.TutorialBuilder;
import sourcetutor.core.models.TutorialDocument;
import sourcetutor.core.models.TutorialOptions;
import sourcetutor.core.repositories.DefinitionRepository;
import sourcetutor.core.repositories.MasterRepository;
import sourcetutor.core.repositories.TutorialRepository;

import java.sql.SQLException;
import java.util.function.Consumer;

/** ④ 手順書を作るの入口: 保存した本文から解析し直し、公式の定義を添えて手順書を組み立て、保存する。 */
public final class TutorialService {
    private final RegistrationService registration;
    private final TutorialRepository tutorials;
    private final MasterRepository master;
    private final DefinitionRepository definitions;

    public TutorialService(RegistrationService registration, TutorialRepository tutorials, MasterRepository master, DefinitionRepository definitions) {
        this.registration = registration;
        this.tutorials = tutorials;
        this.master = master;
        this.definitions = definitions;
    }

    /** 取り込んだ公式の定義（無ければ空）。 */
    public DefinitionCatalog loadCatalog() throws SQLException {
        return new DefinitionCatalog(definitions.getKeywords(), definitions.getFeatures());
    }

    /** 作って保存する。戻り値は保存した手順書（tutorialId 入り）。 */
    public TutorialDocument generate(int projectId, TutorialOptions options, Consumer<String> progress) throws SQLException {
        report(progress, "登録したソースを読み込んで解析し直しています…");
        var analysis = registration.rebuildFromDatabase(projectId);
        report(progress, "公式の定義を読み込んでいます…");
        var catalog = loadCatalog();
        report(progress, "手順書を組み立てています…（" + analysis.files.size() + " ファイル）");
        var builder = new TutorialBuilder(new ItemTemplateResolver(master.getItemTemplates()), master.getGlossary(), catalog);
        var doc = builder.build(analysis, options);
        doc.projectId = projectId;
        report(progress, "保存しています…（" + doc.stepCount() + " 手順）");
        long saveStart = System.currentTimeMillis();
        tutorials.save(doc);
        doc.elapsedMillis += System.currentTimeMillis() - saveStart;
        report(progress, "完了: " + doc.chapterCount() + " 章 / " + doc.stepCount() + " 手順");
        return doc;
    }

    private static void report(Consumer<String> progress, String message) {
        if (progress != null) progress.accept(message);
    }
}
