import XCTest

/// End-to-end report flow through the real UI, against the backend given in `TAXISTES_IT_BASE_URL`
/// (passed as `TEST_RUNNER_TAXISTES_IT_BASE_URL`). Skipped without it.
final class ReportFlowUITests: XCTestCase {
    private var baseURL: String?

    override func setUpWithError() throws {
        continueAfterFailure = false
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

    @MainActor
    func testAnonymousReportWithAnUnknownPlace() throws {
        for language in ["fr", "en", "ar"] {
            let app = launch(language: language)
            // the app opens on the home ranking since Phase 7: the map is the second tab
            app.tabBars.buttons.element(boundBy: 1).tap()
            XCTAssertTrue(app.buttons["map.report"].waitForExistence(timeout: 10))
            app.buttons["map.report"].tap()

            // Step 1: a plate.
            let series = app.textFields["plate.series"]
            XCTAssertTrue(series.waitForExistence(timeout: 5))
            series.tap()
            series.typeText("123")
            app.textFields["plate.number"].tap()
            app.textFields["plate.number"].typeText("4567")
            app.buttons["report.continue"].tap()

            // Step 2: the first incident type.
            let type = app.buttons["type.REFUSED_TO_STOP"]
            XCTAssertTrue(type.waitForExistence(timeout: 10))
            type.tap()
            app.buttons["report.continue"].tap()

            // Step 3: no place.
            let unknown = app.switches["report.unknownPlace"]
            XCTAssertTrue(unknown.waitForExistence(timeout: 5))
            unknown.switches.firstMatch.tap()
            app.buttons["report.continue"].tap()

            // Step 4: send.
            app.buttons["report.send"].tap()
            XCTAssertTrue(app.buttons["report.done"].waitForExistence(timeout: 15), "no confirmation in \(language)")
            let screenshot = XCTAttachment(screenshot: app.screenshot())
            screenshot.name = "report-done-\(language)"
            screenshot.lifetime = .keepAlways
            add(screenshot)
            app.buttons["report.done"].tap()
            XCTAssertTrue(app.buttons["map.report"].waitForExistence(timeout: 5))
            app.terminate()
        }
    }

    @MainActor
    func testAnonymousAccountShowsTheRecoveryCodeOnce() throws {
        let app = launch(language: "fr")
        app.tabBars.buttons.element(boundBy: 3).tap() // profile: home, map, search, profile
        let create = app.buttons["account.create"]
        XCTAssertTrue(create.waitForExistence(timeout: 5))
        create.tap()
        let code = app.staticTexts["recovery.code"]
        XCTAssertTrue(code.waitForExistence(timeout: 15))
        XCTAssertEqual(code.label.count, 23) // XXXXX-XXXXX-XXXXX-XXXXX
        app.buttons["recovery.saved"].tap()
        XCTAssertTrue(app.staticTexts["account.pseudonym"].waitForExistence(timeout: 10))
    }
}
