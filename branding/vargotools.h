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

    auto* quick = new QToolBar(tr("Quick access"), &window);
    quick->setObjectName(QStringLiteral("vargoQuickAccess"));
    quick->setMovable(true);
    for (const char* name : {"actionOpen", "actionSave", "actionPrint", "actionFind", "actionFitPage", "actionFitWidth"}) {
        if (auto* action = window.findChild<QAction*>(QString::fromLatin1(name)))
            quick->addAction(action);
    }
    window.addToolBar(Qt::TopToolBarArea, quick);
    if (auto* view = window.findChild<QMenu*>(QStringLiteral("menuView")))
        view->addAction(quick->toggleViewAction());
}
