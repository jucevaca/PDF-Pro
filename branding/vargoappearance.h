#pragma once

#include <QApplication>
#include <QMainWindow>
#include <QPalette>
#include <QColor>
#include <QString>

/* Apply the VARGO accent styling without changing document rendering or actions. */
inline void applyVargoAppearance(QMainWindow& window)
{
    const bool dark = window.palette().color(QPalette::Window).lightness() < 128;
    const QString surface = dark ? QStringLiteral("#202B39") : QStringLiteral("#F3F6FA");
    const QString foreground = dark ? QStringLiteral("#E8EFF8") : QStringLiteral("#102B50");
    const QString border = dark ? QStringLiteral("#3A4A60") : QStringLiteral("#CDD8E5");
    const QString hover = dark ? QStringLiteral("#324760") : QStringLiteral("#DCEBFA");
    const QString selected = dark ? QStringLiteral("#38597D") : QStringLiteral("#C9DFF5");
    const QString disabled = dark ? QStringLiteral("#8592A2") : QStringLiteral("#8995A5");

    const QString chrome = QStringLiteral(
        "QMainWindow QMenuBar { background: %1; color: %2; padding: 3px; }"
        "QMainWindow QMenuBar::item { padding: 5px 9px; border-radius: 4px; }"
        "QMainWindow QMenuBar::item:selected { background: %4; }"
        "QMainWindow QToolBar { background: %1; border: none; border-bottom: 1px solid %3; spacing: 4px; padding: 4px; }"
        "QMainWindow QToolBar QToolButton { color: %2; border: 1px solid transparent; border-radius: 4px; padding: 4px; }"
        "QMainWindow QToolBar QToolButton:hover { background: %4; border-color: %3; }"
        "QMainWindow QToolBar QToolButton:checked, QMainWindow QToolBar QToolButton:pressed { background: %5; border-color: %3; }"
        "QMainWindow QToolBar QToolButton:disabled { color: %6; }"
        "QMainWindow QStatusBar { background: %1; color: %2; border-top: 1px solid %3; }"
        "QMainWindow QDockWidget::title { background: %1; color: %2; padding: 5px; }"
        "QDockWidget#vargoRibbon QTabWidget::pane { border: 1px solid %3; background: %1; }"
        "QDockWidget#vargoRibbon QTabBar::tab { background: %1; color: %2; padding: 7px 13px; border-bottom: 2px solid transparent; }"
        "QDockWidget#vargoRibbon QTabBar::tab:selected { background: %5; border-bottom: 2px solid #397EC2; }"
        "QDockWidget#vargoRibbon QTabBar::tab:hover { background: %4; }"
        "QDockWidget#vargoQuickTools QToolButton { color: %2; padding: 7px; border: 1px solid transparent; border-radius: 5px; }"
        "QDockWidget#vargoQuickTools QToolButton:hover { background: %4; border-color: %3; }"
        "QDockWidget#vargoQuickTools QToolButton:disabled { color: %6; }"
        "QPushButton#vargoOpenPdf { background: #174C82; color: white; padding: 9px 30px; border: 1px solid #397EC2; border-radius: 6px; font-weight: bold; }"
        "QPushButton#vargoOpenPdf:hover { background: #2466A3; }"
    ).arg(surface, foreground, border, hover, selected, disabled);
    window.setStyleSheet(window.styleSheet() + chrome);
}
