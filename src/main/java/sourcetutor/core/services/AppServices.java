package sourcetutor.core.services;

import sourcetutor.core.data.AppConfig;
import sourcetutor.core.data.Database;
import sourcetutor.core.definitions.DefinitionDownloader;
import sourcetutor.core.repositories.DefinitionRepository;
import sourcetutor.core.repositories.MasterRepository;
import sourcetutor.core.repositories.ProjectRepository;
import sourcetutor.core.repositories.TutorialRepository;

import java.util.function.BiFunction;

/** 画面から使う部品を 1 か所で組み立てる（画面は SQL を書かず、ここのサービスだけを呼ぶ）。 */
public final class AppServices {
    public final Database db;
    public final MasterRepository master;
    public final ProjectRepository projects;
    public final TutorialRepository tutorials;
    public final DefinitionRepository definitions;
    public final RegistrationService registration;
    public final BulkRegistrationService bulk;
    public final TutorialService tutorialService;
    public final LanguageDefinitionService definitionService;
    public final MaintenanceService maintenance;

    public AppServices(String connectionString) {
        this(connectionString, null);
    }

    public AppServices(String connectionString, BiFunction<Integer, String, DefinitionDownloader> downloaderFactory) {
        db = new Database(connectionString);
        master = new MasterRepository(db);
        projects = new ProjectRepository(db);
        tutorials = new TutorialRepository(db);
        definitions = new DefinitionRepository(db);
        registration = new RegistrationService(projects, master);
        bulk = new BulkRegistrationService(registration, projects);
        tutorialService = new TutorialService(registration, tutorials, master, definitions);
        definitionService = new LanguageDefinitionService(definitions, master, projects, downloaderFactory);
        maintenance = new MaintenanceService(db);
    }

    public static AppServices fromConfig() {
        return new AppServices(AppConfig.load().connectionString());
    }
}
