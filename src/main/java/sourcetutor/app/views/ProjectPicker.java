package sourcetutor.app.views;

import sourcetutor.app.AppState;
import sourcetutor.app.UiTheme;
import sourcetutor.core.models.ProjectSummary;
import sourcetutor.core.services.AppServices;

import javax.swing.DefaultComboBoxModel;
import javax.swing.JComboBox;
import java.util.function.Consumer;

/** 登録済みのプロジェクトを選ぶ欄（②・③・④ で共通）。選んだものは AppState に覚える。 */
final class ProjectPicker extends JComboBox<ProjectSummary> {
    private final AppServices services;
    private final AppState state;
    private boolean loading;

    ProjectPicker(AppServices services, AppState state, Consumer<ProjectSummary> onChange) {
        this.services = services;
        this.state = state;
        setFont(UiTheme.BASE);
        setPrototypeDisplayValue(prototype());
        addActionListener(e -> {
            if (loading) return;
            var p = (ProjectSummary) getSelectedItem();
            state.selectProject(p == null ? null : p.projectId);
            onChange.accept(p);
        });
    }

    private static ProjectSummary prototype() {
        var p = new ProjectSummary();
        p.projectId = 999;
        p.projectName = "ExpenseAccountingJava（とても長いプロジェクト名）";
        return p;
    }

    /** 一覧を読み直し、AppState で選んでいるものを選ぶ。戻り値は選んだもの。 */
    ProjectSummary reload() {
        loading = true;
        try {
            var model = new DefaultComboBoxModel<ProjectSummary>();
            ProjectSummary selected = null;
            for (var p : services.projects.list()) {
                model.addElement(p);
                if (state.projectId() != null && p.projectId == state.projectId()) selected = p;
            }
            if (selected == null && model.getSize() > 0) selected = model.getElementAt(0);
            model.setSelectedItem(selected);
            setModel(model);
            state.selectProject(selected == null ? null : selected.projectId);
            return selected;
        } catch (Exception ex) {
            state.status("プロジェクトの一覧を読めませんでした: " + ex.getMessage());
            return null;
        } finally {
            loading = false;
        }
    }
}
