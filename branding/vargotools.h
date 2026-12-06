#pragma once
#include <QMainWindow>
#include <QAction>
#include <QDockWidget>
#include <QToolButton>
#include <QToolBar>
#include <QVBoxLayout>
#include <QWidget>
#include <QCoreApplication>
#include <QMenuBar>
#include <QMenu>
#include <QLabel>
#include <QTabWidget>
#include <QHBoxLayout>
#include <QScrollArea>
#include <QSizePolicy>
#include <QFont>
#include <QStyle>
#include <initializer_list>
#include <functional>

inline void installVargoTools(QMainWindow& window, bool editor)
{
    auto tr = [](const char* s) { return QCoreApplication::translate("VargoTools", s); };
    auto* dock = new QDockWidget(tr("Quick tools"), &window);
    dock->setObjectName(QStringLiteral("vargoQuickTools"));
    dock->setAllowedAreas(Qt::LeftDockWidgetArea | Qt::RightDockWidgetArea);
    auto* body = new QWidget(dock);
    auto* layout = new QVBoxLayout(body);
    layout->setContentsMargins(8, 8, 8, 8);
    layout->setSpacing(5);
    auto add = [&](const char* name) {
        auto* action = window.findChild<QAction*>(QString::fromLatin1(name));
        if (!action) return;
        auto* button = new QToolButton(body);
        button->setDefaultAction(action);
        button->setToolButtonStyle(Qt::ToolButtonTextBesideIcon);
        button->setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Preferred);
        layout->addWidget(button);
    };
    auto section = [&](const char* label) {
        auto* heading = new QLabel(tr(label), body);
        QFont font = heading->font();
        font.setBold(true);
        heading->setFont(font);
        layout->addWidget(heading);
    };
    section("Document");
    add("actionOpen");
    if (editor) { add("actionSave"); add("actionSave_As"); }
    add("actionPrint");
    section("View");
    add("actionFind");
    add("actionFitWidth");
    add("actionFitPage");
    add("actionSelectText");
    if (editor) {
        section("Review and protect");
        add("actionCreateTextHighlight");
        add("actionStickyNoteComment");
        add("actionRecognizeText");
        add("actionOptimize");
        add("actionEncryption");
    }
    layout->addStretch();
    dock->setWidget(body);
    window.addDockWidget(Qt::RightDockWidgetArea, dock);
    if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView"))) {
        view->addSeparator();
        view->addAction(dock->toggleViewAction());
    }

    // Preserve the original toolbar (page and zoom controls), but hide it by default.
    if (auto* standard = window.findChild<QToolBar*>(QStringLiteral("mainToolBar"))) {
        standard->hide();
        if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView")))
            view->addAction(standard->toggleViewAction());
    }

    // Keep the original menus available and mirror their actions in a tabbed ribbon.
    auto* ribbon = new QToolBar(tr("Ribbon"), &window);
    ribbon->setObjectName(QStringLiteral("vargoRibbon"));
    ribbon->setAllowedAreas(Qt::TopToolBarArea);
    ribbon->setMovable(false);
    auto* tabs = new QTabWidget(ribbon);
    tabs->setDocumentMode(true);
    tabs->setSizePolicy(QSizePolicy::Expanding, QSizePolicy::Preferred);
    // Plugin actions are owned by their plugins rather than by the main window.
    // Find their actual QAction objects through the existing menus.
    std::function<QAction*(QMenu*, const QString&)> findMenuAction;
    findMenuAction = [&](QMenu* menu, const QString& name) -> QAction* {
        if (!menu) return nullptr;
        for (QAction* action : menu->actions()) {
            if (action->objectName() == name) return action;
            if (auto* found = findMenuAction(action->menu(), name)) return found;
        }
        return nullptr;
    };
    auto findAction = [&](const char* name) -> QAction* {
        const QString id = QString::fromLatin1(name);
        if (auto* action = window.findChild<QAction*>(id)) return action;
        for (QAction* top : window.menuBar()->actions())
            if (auto* action = findMenuAction(top->menu(), id)) return action;
        return nullptr;
    };
    auto category = [&](const char* label, std::initializer_list<const char*> names) {
        auto* scroll = new QScrollArea(tabs);
        scroll->setWidgetResizable(true);
        scroll->setFrameShape(QFrame::NoFrame);
        scroll->setVerticalScrollBarPolicy(Qt::ScrollBarAlwaysOff);
        auto* page = new QWidget(scroll);
        auto* row = new QHBoxLayout(page);
        row->setContentsMargins(6, 4, 6, 4);
        row->setSpacing(6);
        int count = 0;
        for (const char* name : names) {
            auto* action = findAction(name);
            if (!action) continue;
            auto* button = new QToolButton(page);
            button->setDefaultAction(action);
            button->setToolButtonStyle(Qt::ToolButtonTextUnderIcon);
            button->setIconSize(QSize(24, 24));
            button->setMinimumHeight(58);
            row->addWidget(button);
            ++count;
        }
        row->addStretch();
        scroll->setWidget(page);
        scroll->setMinimumHeight(90);
        if (count) tabs->addTab(scroll, tr(label));
        else delete scroll;
    };
    // Use scalable platform icons for core navigation where appropriate.
    const auto setIcon = [&](const char* name, QStyle::StandardPixmap icon) {
        if (auto* action = window.findChild<QAction*>(QString::fromLatin1(name)))
            action->setIcon(window.style()->standardIcon(icon));
    };
    setIcon("actionOpen", QStyle::SP_DialogOpenButton);
    setIcon("actionSave", QStyle::SP_DialogSaveButton);
    setIcon("actionGoToNextPage", QStyle::SP_ArrowRight);
    setIcon("actionGoToPreviousPage", QStyle::SP_ArrowLeft);
    category("Home", {"actionOpen", "actionSave", "actionSave_As", "actionPrint", "actionFind", "actionUndo", "actionRedo"});
    category("View", {"actionFitPage", "actionFitWidth", "actionZoom_In", "actionZoom_Out", "actionRotateLeft", "actionRotateRight", "actionFullscreenMode", "actionGoToPreviousPage", "actionGoToNextPage"});
    category("Text", {"actionSelectText", "actionSelectTable", "actionSelectTextAll", "actionCopyText"});
    if (editor) {
        category("Edit PDF", {"editortool_activateAction", "editortool_createTextAction", "editortool_createSvgImageAction", "editortool_createFreehandCurveAction", "editortool_createRectangleAction", "editortool_undoAction", "editortool_redoAction"});
        category("Sign PDF", {"signaturetool_activateAction", "signaturetool_createFreehandCurveAction", "signaturetool_createTextAction", "signaturetool_createSvgImageAction", "signaturetool_clearAction", "signaturetool_signElectronicallyAction", "signaturetool_signDigitallyAction", "signaturetool_certificatesAction"});
        category("Review", {"actionCreateTextHighlight", "actionCreateTextUnderline", "actionCreateTextStrikeout", "actionStickyNoteComment", "actionDeleteAnnotation"});
        category("Insert", {"actionInlineText", "actionCreateHyperlink", "actionInsertPageNumbers", "actionCreateRectangle", "actionCreateEllipse", "actionCreateFreehandCurve"});
        category("OCR", {"actionRecognizeText", "actionPrepareScannedPages", "actionBatchRecognizeText", "actionManageOCRLanguages"});
        category("Optimize", {"actionOptimize", "actionOptimizeImages", "actionCreateBitonalDocument", "actionRender_to_Images"});
        category("Protect", {"actionEncryption", "actionSanitize", "actionRemoveExternalLinks", "actionCertificateManager"});
    }
    ribbon->addWidget(tabs);
    window.addToolBarBreak(Qt::TopToolBarArea);
    window.addToolBar(Qt::TopToolBarArea, ribbon);
    if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView")))
        view->addAction(ribbon->toggleViewAction());

}
