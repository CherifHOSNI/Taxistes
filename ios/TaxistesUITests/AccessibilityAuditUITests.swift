import XCTest

/// Xcode's accessibility audit (Phase 8) on every tab and on the report flow, in French and in Tunisian (right
/// to left): contrast, element descriptions, hit regions, clipped text and Dynamic Type. Against the backend given
/// in `TAXISTES_IT_BASE_URL`, like `ReportFlowUITests`. Skipped without it.
final class AccessibilityAuditUITests: XCTestCase {
    private var baseURL: String?

    override func setUpWithError() throws {
        continueAfterFailure = true
        baseURL = ProcessInfo.processInfo.environment["TAXISTES_IT_BASE_URL"]
        try XCTSkipIf(baseURL == nil, "set TAXISTES_IT_BASE_URL to run the UI tests against a backend")
    }

    @MainActor
    private func launch(language: String) -> XCUIApplication {
        let app = XCUIApplication()
        app.launchEnvironment["TAXISTES_API_BASE_URL"] = baseURL
        app.launchArguments += ["-taxistes.language", language, "-taxistes.onboarded", "YES", "-taxistes.debug.signedOut", "YES"]
        app.launch()
        return app
    }

    /// The base map is drawn by MapLibre: its tiles, attribution and compass are not ours to fix.
    @MainActor
    private func audit(_ app: XCUIApplication, _ screen: String) throws {
        try app.performAccessibilityAudit { issue in
            let element = issue.element
            let inMap = [element?.identifier, element?.label].compactMap { $0 }
                .contains { $0.localizedCaseInsensitiveContains("maplibre") || $0.localizedCaseInsensitiveContains("attribution")
                    || $0.localizedCaseInsensitiveContains("compass") || $0 == "Map" }
            if !inMap {
                print("a11y[\(screen)] \(issue.auditType): \(issue.compactDescription) — \(element?.debugDescription.prefix(160) ?? "no element")")
            }
            return inMap
        }
    }

    @MainActor
    func testEveryTabPassesTheAudit() throws {
        for language in ["fr", "ar"] {
            let app = launch(language: language)
            let tabs = app.tabBars.buttons
            XCTAssertTrue(tabs.firstMatch.waitForExistence(timeout: 10))
            for index in 0..<tabs.count {
                tabs.element(boundBy: index).tap()
                sleep(2) // lists and the map load from the backend
                try audit(app, "\(language) tab \(index)")
            }
            app.terminate()
        }
    }

    @MainActor
    func testTheReportFlowPassesTheAudit() throws {
        for language in ["fr", "ar"] {
            let app = launch(language: language)
            app.tabBars.buttons.element(boundBy: 1).tap()
            XCTAssertTrue(app.buttons["map.report"].waitForExistence(timeout: 10))
            app.buttons["map.report"].tap()
            XCTAssertTrue(app.textFields["plate.series"].waitForExistence(timeout: 5))
            try audit(app, "\(language) report taxi")
            app.buttons["report.continue"].tap()

            XCTAssertTrue(app.buttons["type.REFUSED_TO_STOP"].waitForExistence(timeout: 10))
            try audit(app, "\(language) report type")
            app.buttons["type.REFUSED_TO_STOP"].tap()
            app.buttons["report.continue"].tap()

            let unknown = app.switches["report.unknownPlace"]
            XCTAssertTrue(unknown.waitForExistence(timeout: 5))
            try audit(app, "\(language) report place")
            unknown.switches.firstMatch.tap()
            app.buttons["report.continue"].tap()

            XCTAssertTrue(app.buttons["report.send"].waitForExistence(timeout: 5))
            try audit(app, "\(language) report details")
            app.buttons["report.send"].tap()
            XCTAssertTrue(app.buttons["report.done"].waitForExistence(timeout: 15))
            try audit(app, "\(language) report done")
            app.terminate()
        }
    }
}
