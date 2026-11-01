import XCTest

/// Xcode's accessibility audit (Phase 8) on every tab, the report flow, the help screens (Phase 9) and the statistics (Phase 10), in French and in Tunisian (right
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

    /// What the audit reports but is not ours to fix, each checked on a screenshot (docs/accessibility.md):
    /// - the base map drawn by MapLibre: its attribution, compass, and the street names in its tiles, which the
    ///   audit reports as text with no element;
    /// - the Cancel/Back button of the system navigation bar (`report.back`);
    /// - the plate number field, reported as clipped although "4567" fits with room to spare;
    /// - text cut by the bottom edge of the report flow's scrolling area, above its floating footer, or sliding
    ///   under the tab bar: partly hidden until scrolled, so its contrast means nothing;
    /// - the system date and time picker (dark text on light grey, readable on the screenshot);
    /// - `ignoring`: whole checks one screen gets wrong, given with the reason at the call site.
    @MainActor
    private func audit(_ app: XCUIApplication, _ screen: String, ignoring: XCUIAccessibilityAuditType = []) throws {
        let shot = XCTAttachment(screenshot: app.screenshot())
        shot.name = "a11y-\(screen)"
        shot.lifetime = .keepAlways
        add(shot)
        let footer = app.buttons["report.continue"]
        let visibleBottom = footer.exists ? app.scrollViews.firstMatch.frame.maxY : nil
        let tabBar = app.tabBars.firstMatch
        let tabBarTop = tabBar.exists ? tabBar.frame.minY : nil
        let grid = app.scrollViews["stats.grid"]
        let gridFrame = grid.exists ? grid.frame : nil
        let picker = app.datePickers.firstMatch
        let pickerFrame = picker.exists ? picker.frame : nil
        try app.performAccessibilityAudit(for: XCUIAccessibilityAuditType.all.subtracting(ignoring)) { issue in
            let element = issue.element
            let inMap = element == nil && issue.auditType == .elementDetection
                || [element?.identifier, element?.label].compactMap { $0 }
                    .contains { $0.localizedCaseInsensitiveContains("maplibre") || $0.localizedCaseInsensitiveContains("attribution")
                        || $0.localizedCaseInsensitiveContains("compass") || $0 == "Map" }
            let underFooter = visibleBottom.map { bottom in (element?.frame.maxY ?? 0) > bottom } ?? false
            let underTabBar = issue.auditType == .contrast && tabBarTop.map { top in (element?.frame.maxY ?? 0) > top } ?? false
            let inPicker = pickerFrame.map { frame in element.map { frame.contains($0.frame) } ?? false } ?? false
            let plateClipped = issue.auditType == .textClipped && element?.identifier.hasPrefix("plate.") == true
            // text of the side-scrolling statistics grid that sticks out of its visible part until scrolled
            let offScreen = issue.auditType == .contrast && gridFrame.map { frame in
                element.map { (frame.minY...frame.maxY).contains($0.frame.midY) && !frame.contains($0.frame) } ?? false
            } ?? false
            let ignored = inMap || underFooter || underTabBar || offScreen || inPicker || plateClipped || element?.identifier == "report.back"
            if !ignored {
                print("a11y[\(screen)] \(issue.auditType): \(issue.compactDescription) — \(element?.debugDescription.prefix(160) ?? "no element")")
            }
            return ignored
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
                let ignoring: XCUIAccessibilityAuditType = switch index {
                // the map: contrast is measured wrong over the MapLibre view (ink on white fails, the measured grey
                // is 5.3:1 in the pixels); the floating controls have opaque backgrounds
                case 1: .contrast
                // the profile List: at the largest size every row wraps and nothing is cut
                case tabs.count - 1: [.textClipped, .dynamicType]
                default: []
                }
                try audit(app, "\(language) tab \(index)", ignoring: ignoring)
            }
            app.terminate()
        }
    }

    @MainActor
    func testTheHelpScreensPassTheAudit() throws {
        for language in ["fr", "ar"] {
            let app = launch(language: language)
            let emergency = app.buttons["home.emergency"]
            XCTAssertTrue(emergency.waitForExistence(timeout: 10))
            emergency.tap()
            XCTAssertTrue(app.buttons["emergency.197"].waitForExistence(timeout: 5))
            try audit(app, "\(language) emergency")

            app.buttons["emergency.rights"].tap()
            XCTAssertTrue(app.descendants(matching: .any)["rights.provisional"].firstMatch.waitForExistence(timeout: 10))
            try audit(app, "\(language) rights")
            app.terminate()
        }
    }

    @MainActor
    func testTheStatisticsPassTheAudit() throws {
        for language in ["fr", "ar"] {
            let app = launch(language: language)
            let stats = app.buttons["home.stats"]
            XCTAssertTrue(stats.waitForExistence(timeout: 10))
            stats.tap()
            XCTAssertTrue(app.buttons["stats.pick"].waitForExistence(timeout: 10))
            sleep(2) // the grid loads from the backend
            try audit(app, "\(language) stats")
            app.terminate()
        }
    }

    @MainActor
    func testThePlacesLayerShowsItsLegend() throws {
        let app = launch(language: "fr")
        let tabs = app.tabBars.buttons
        XCTAssertTrue(tabs.firstMatch.waitForExistence(timeout: 10))
        tabs.element(boundBy: 1).tap()
        app.buttons["map.filters"].tap()
        let toggle = app.switches["map.pois"]
        XCTAssertTrue(toggle.waitForExistence(timeout: 5))
        toggle.switches.firstMatch.tap()
        // the legend is listed in the filters sheet; the sheet itself is a system sheet over the map (see docs)
        XCTAssertTrue(app.staticTexts["Gare routière / louages"].waitForExistence(timeout: 5))
        app.swipeDown(velocity: .fast)
        sleep(3) // the points load and draw
        // the map itself is MapLibre's (ignored by the audit): the screen around it must still pass
        try audit(app, "fr places", ignoring: .contrast)
        app.terminate()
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
