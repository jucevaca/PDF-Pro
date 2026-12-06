// MIT License
//
// Copyright (c) 2018-2026 Jakub Melka and Contributors
//
// Permission is hereby granted, free of charge, to any person obtaining a copy
// of this software and associated documentation files (the "Software"), to deal
// in the Software without restriction, including without limitation the rights
// to use, copy, modify, merge, publish, distribute, sublicense, and/or sell
// copies of the Software, and to permit persons to whom the Software is
// furnished to do so, subject to the following conditions:
//
// The above copyright notice and this permission notice shall be included in all
// copies or substantial portions of the Software.
//
// THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND, EXPRESS OR
// IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES OF MERCHANTABILITY,
// FITNESS FOR A PARTICULAR PURPOSE AND NONINFRINGEMENT. IN NO EVENT SHALL THE
// AUTHORS OR COPYRIGHT HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER
// LIABILITY, WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING FROM,
// OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR OTHER DEALINGS IN THE
// SOFTWARE.

#include "pdfeditormainwindow.h"
#include "pdfconstants.h"
#include "pdfsecurityhandler.h"
#include "pdfwidgetutils.h"
#include "pdfviewersettings.h"
#include "pdfapplicationtranslator.h"
#include "pdfsettings.h"

#include <QSettings>
#include <QApplication>
#include <QCommandLineParser>
#include "../branding/vargoappearance.h"
#include "../branding/vargotools.h"
#include <QSplashScreen>
#include <QPainter>
#include <QFont>

#include "pdfdbgheap.h"

int main(int argc, char *argv[])
{
#if defined(PDF4QT_USE_DBG_HEAP)
    _CrtSetDbgFlag( _CRTDBG_ALLOC_MEM_DF | _CRTDBG_LEAK_CHECK_DF );
#endif

    QApplication::setAttribute(Qt::AA_CompressHighFrequencyEvents, true);
    QApplication application(argc, argv);

    QCoreApplication::setOrganizationName("VARGO");
    QCoreApplication::setApplicationName("VARGAS PDF PRO");
    QCoreApplication::setApplicationVersion(pdf::PDF_LIBRARY_VERSION);
    QApplication::setApplicationDisplayName(QApplication::translate("Application", "VARGAS PDF PRO"));

    QCommandLineOption noDrm("no-drm", "Disable DRM settings of documents.");
    QCommandLineOption lightGui("theme-light", "Use a light theme for the GUI.");
    QCommandLineOption darkGui("theme-dark", "Use a dark theme for the GUI.");
    QCommandLineOption configPath = pdf::PDFSettings::getConfigPathOption();

    QCommandLineParser parser;
    parser.setApplicationDescription(QCoreApplication::applicationName());
    parser.addOption(noDrm);
    parser.addOption(lightGui);
    parser.addOption(darkGui);
    parser.addOption(configPath);
    parser.addHelpOption();
    parser.addVersionOption();
    parser.addPositionalArgument("file", "The PDF file to open.");
    parser.process(application);
    pdf::PDFSettings::applyCommandLineSettingsPath(parser);

    if (parser.isSet(noDrm))
    {
        pdf::PDFSecurityHandler::setNoDRMMode();
    }

    pdf::PDFApplicationTranslator translator;
    translator.loadSettings();
    translator.installTranslator();

    bool isLightGui = false;
    bool isDarkGui = false;
    const pdfviewer::PDFViewerSettings::ColorScheme colorScheme = pdfviewer::PDFViewerSettings::getColorSchemeStatic();
    switch (colorScheme)
    {
        case pdfviewer::PDFViewerSettings::AutoScheme:
            isLightGui = parser.isSet(lightGui);
            isDarkGui = parser.isSet(darkGui);
            break;

        case pdfviewer::PDFViewerSettings::LightScheme:
            isLightGui = true;
            break;

        case pdfviewer::PDFViewerSettings::DarkScheme:
            isDarkGui = true;
            break;

        default:
            Q_ASSERT(false);
            break;
    }

    pdf::PDFWidgetUtils::setDarkTheme(isLightGui, isDarkGui);

    QIcon appIcon(":/app-icon.svg");
    QApplication::setWindowIcon(appIcon);

    QPixmap splashImage(640, 320);
    splashImage.fill(QColor("#102B50"));
    {
        QPainter painter(&splashImage);
        painter.setRenderHint(QPainter::Antialiasing);
        appIcon.paint(&painter, QRect(270, 36, 100, 100));
        painter.setPen(Qt::white);
        painter.setFont(QFont("Segoe UI", 26, QFont::Bold));
        painter.drawText(QRect(0, 150, 640, 62), Qt::AlignCenter, QStringLiteral("VARGAS PDF PRO"));
        painter.setFont(QFont("Segoe UI", 12));
        painter.drawText(QRect(0, 220, 640, 40), Qt::AlignCenter, QStringLiteral("VARGO | Powered by PDF4QT"));
    }
    QSplashScreen splash(splashImage);
    splash.show();
    application.processEvents();

    pdfviewer::PDFEditorMainWindow mainWindow;
    installVargoTools(mainWindow, true);
    applyVargoAppearance(mainWindow);
    mainWindow.show();
    splash.finish(&mainWindow);

    QStringList arguments = parser.positionalArguments();
    if (!arguments.isEmpty())
    {
        mainWindow.getProgramController()->openDocument(arguments.front());
    }

    return application.exec();
}
