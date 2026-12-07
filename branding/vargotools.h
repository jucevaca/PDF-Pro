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
#include <QTabBar>
#include <QMessageBox>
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
    window.setCorner(Qt::BottomLeftCorner, Qt::BottomDockWidgetArea);
    window.setCorner(Qt::BottomRightCorner, Qt::BottomDockWidgetArea);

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
    auto* quickToolsScroll = new QScrollArea(dock);
    quickToolsScroll->setWidgetResizable(true);
    quickToolsScroll->setWidget(body);
    dock->setWidget(quickToolsScroll);
    window.addDockWidget(Qt::RightDockWidgetArea, dock);
    dock->hide();
    if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView"))) {
        view->addSeparator();
        view->addAction(dock->toggleViewAction());
    }

    // Keep plugin toolbars and page/zoom fields available on demand.
    if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView")))
    {
        auto* toolbars = view->addMenu(tr("Toolbars"));
        const auto existingToolbars = window.findChildren<QToolBar*>(QString(), Qt::FindDirectChildrenOnly);
        for (QToolBar* toolbar : existingToolbars)
        {
            toolbars->addAction(toolbar->toggleViewAction());
            toolbar->hide();
        }
        toolbars->menuAction()->setVisible(!existingToolbars.isEmpty());
    }

    auto* ribbon = new QDockWidget(tr("Ribbon"), &window);
    ribbon->setObjectName(QStringLiteral("vargoRibbon"));
    ribbon->setAllowedAreas(Qt::TopDockWidgetArea);
    ribbon->setFeatures(QDockWidget::NoDockWidgetFeatures);
    auto* ribbonTitle = new QWidget(ribbon);
    ribbonTitle->setFixedHeight(0);
    ribbon->setTitleBarWidget(ribbonTitle);
    auto* tabs = new QTabWidget(ribbon);
    tabs->setDocumentMode(true);
    tabs->tabBar()->setExpanding(false);
    tabs->setUsesScrollButtons(true);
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
    ribbon->setWidget(tabs);
    window.addDockWidget(Qt::TopDockWidgetArea, ribbon);
    if (auto* helpMenu = window.findChild<QMenu*>(QStringLiteral("menuHelp")))
    {
        if (auto* sponsor = window.findChild<QAction*>(QStringLiteral("actionBecomeASponsor")))
            helpMenu->removeAction(sponsor);

        auto* help = new QAction(tr("VARGO PDF Help"), helpMenu);
        const auto actions = helpMenu->actions();
        helpMenu->insertAction(actions.isEmpty() ? nullptr : actions.first(), help);
        QObject::connect(help, &QAction::triggered, &window, [&window, editor, tr]() {
            QString instructions = tr("Use Home to open a PDF. Use View to change the page layout or zoom, and Text to select and copy text.");
            if (editor)
            {
                instructions += QStringLiteral("\n\n") + tr("To add a signature image, open a PDF and choose Sign PDF, then Activate signature creator. Import and place the image, apply it with Sign Electronically, and save the PDF.");
            }
            else
            {
                instructions += QStringLiteral("\n\n") + tr("Open VARGO PDF Pro from the Start menu to edit or sign a PDF.");
            }
            QMessageBox::information(&window, tr("VARGO PDF Help"), instructions);
        });
    }
    // Keep the full command set in the ribbon and reuse the existing search widget.
    auto* classicMenu = window.menuBar();
    auto* corner = new QWidget(tabs);
    auto* cornerLayout = new QHBoxLayout(corner);
    cornerLayout->setContentsMargins(4, 0, 4, 0);
    if (auto* search = classicMenu->cornerWidget())
    {
        classicMenu->setCornerWidget(nullptr);
        cornerLayout->addWidget(search);
        search->show();
    }

    auto* commands = new QToolButton(corner);
    commands->setText(tr("All commands"));
    commands->setPopupMode(QToolButton::InstantPopup);
    auto* commandMenu = new QMenu(commands);
    const auto registerShortcuts = [&](auto&& visit, QMenu* menu) -> void {
        for (QAction* action : menu->actions())
        {
            if (auto* submenu = action->menu())
                visit(visit, submenu);
            else if (!action->shortcuts().isEmpty() &&
                     (action->shortcutContext() == Qt::WindowShortcut ||
                      action->shortcutContext() == Qt::ApplicationShortcut))
                window.addAction(action);
        }
    };
    for (QAction* action : classicMenu->actions())
    {
        if (auto* menu = action->menu())
        {
            commandMenu->addAction(action);
            registerShortcuts(registerShortcuts, menu);
        }
    }
    commands->setMenu(commandMenu);
    cornerLayout->addWidget(commands);
    tabs->setCornerWidget(corner);
    classicMenu->hide();
}
