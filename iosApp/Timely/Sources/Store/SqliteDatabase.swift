import Foundation
import SQLite3
import TimelyShared

private let SQLITE_TRANSIENT = unsafeBitCast(-1, to: sqlite3_destructor_type.self)

/// The tables, in the same shape Room uses on Android.
///
/// Column names match the Kotlin entity property names exactly, and so does the table naming, for
/// one reason: when the shared backend arrives, both platforms will serialise the same rows to it,
/// and a column called `wasAutoSettled` on one side and `was_auto_settled` on the other becomes a
/// mapping layer nobody maintains.
///
/// Only the tables the iOS app actually reads are here. Badges, the habitat and quests are Android
/// only for now; they are additive and the migration numbering leaves room for them.
final class SqliteDatabase {

    fileprivate var handle: OpaquePointer?

    /// The raw handle, for the one place a last-insert id is needed.
    fileprivate var handleForInsert: OpaquePointer? { handle }

    init(url: URL) {
        if sqlite3_open(url.path, &handle) != SQLITE_OK {
            assertionFailure("Could not open \(url.path): \(lastError)")
        }
        exec("PRAGMA foreign_keys = ON;")
        exec("PRAGMA journal_mode = WAL;")
    }

    deinit { sqlite3_close(handle) }

    private var lastError: String { String(cString: sqlite3_errmsg(handle)) }

    // MARK: - Schema

    func migrate() {
        exec("""
        CREATE TABLE IF NOT EXISTS task_blocks (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            title TEXT NOT NULL,
            description TEXT NOT NULL DEFAULT '',
            category TEXT NOT NULL DEFAULT 'Work',
            dateString TEXT NOT NULL,
            startTimeMinutes INTEGER NOT NULL,
            durationMinutes INTEGER NOT NULL,
            hasFixedTime INTEGER NOT NULL DEFAULT 1,
            isDurationEstimated INTEGER NOT NULL DEFAULT 0,
            isCompleted INTEGER NOT NULL DEFAULT 0,
            isPinned INTEGER NOT NULL DEFAULT 0,
            isDefensiveLocked INTEGER NOT NULL DEFAULT 0,
            energyLevel TEXT NOT NULL DEFAULT 'HIGH_DEEP',
            timeOfDayPreference TEXT NOT NULL DEFAULT 'ANY',
            bufferMinutes INTEGER NOT NULL DEFAULT 10,
            calendarSource TEXT NOT NULL DEFAULT 'LOCAL',
            externalUid TEXT NOT NULL DEFAULT '',
            calendarSubscriptionId INTEGER NOT NULL DEFAULT 0,
            isBacklog INTEGER NOT NULL DEFAULT 0,
            actualMinutesSpent INTEGER NOT NULL DEFAULT 0,
            notes TEXT NOT NULL DEFAULT '',
            isSplitSubtask INTEGER NOT NULL DEFAULT 0,
            parentTaskId INTEGER,
            location TEXT NOT NULL DEFAULT '',
            originLocation TEXT NOT NULL DEFAULT '',
            travelTimeMinutes INTEGER NOT NULL DEFAULT 0,
            travelMode TEXT NOT NULL DEFAULT 'DRIVING',
            leaveAlertMinutes INTEGER NOT NULL DEFAULT 10,
            isMeeting INTEGER NOT NULL DEFAULT 0,
            returnsHomeAfter INTEGER NOT NULL DEFAULT 0,
            wasAutoSettled INTEGER NOT NULL DEFAULT 0,
            recurrenceRule TEXT NOT NULL DEFAULT '',
            recurrenceParentId INTEGER NOT NULL DEFAULT 0,
            recurrenceEndDate TEXT NOT NULL DEFAULT '',
            recurrenceExceptionsCsv TEXT NOT NULL DEFAULT '',
            latitude REAL,
            longitude REAL,
            formattedAddress TEXT,
            distanceKm REAL
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS block_items (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            parentTaskId INTEGER NOT NULL,
            title TEXT NOT NULL,
            isDone INTEGER NOT NULL DEFAULT 0,
            orderIndex INTEGER NOT NULL DEFAULT 0,
            durationMinutes INTEGER NOT NULL DEFAULT 0,
            startTimeMinutes INTEGER NOT NULL DEFAULT -1,
            hasFixedTime INTEGER NOT NULL DEFAULT 0,
            location TEXT NOT NULL DEFAULT '',
            travelTimeMinutes INTEGER NOT NULL DEFAULT 0,
            travelMode TEXT NOT NULL DEFAULT 'DRIVING',
            latitude REAL,
            longitude REAL,
            formattedAddress TEXT
        );
        """)

        // Items became real tasks after the first builds shipped, so an install made before that
        // has the table without these columns. Added rather than recreated: dropping the table
        // would take the user's items with it, and `CREATE TABLE IF NOT EXISTS` above is a no-op
        // on an existing one.
        addColumn(table: "block_items", definition: "startTimeMinutes INTEGER NOT NULL DEFAULT -1")
        addColumn(table: "block_items", definition: "hasFixedTime INTEGER NOT NULL DEFAULT 0")
        addColumn(table: "block_items", definition: "travelMode TEXT NOT NULL DEFAULT 'DRIVING'")

        exec("""
        CREATE TABLE IF NOT EXISTS mascot_profile (
            id INTEGER PRIMARY KEY,
            name TEXT NOT NULL DEFAULT 'Timmy',
            hasBeenNamed INTEGER NOT NULL DEFAULT 0,
            level INTEGER NOT NULL DEFAULT 1,
            currentXp INTEGER NOT NULL DEFAULT 0,
            xpToNextLevel INTEGER NOT NULL DEFAULT 100,
            seedsAvailable INTEGER NOT NULL DEFAULT 0,
            totalSeedsHarvested INTEGER NOT NULL DEFAULT 0,
            goldenSeeds INTEGER NOT NULL DEFAULT 0,
            totalGoldenSeedsHarvested INTEGER NOT NULL DEFAULT 0,
            autopilotEnergy REAL NOT NULL DEFAULT 0.5,
            lastFedTimestamp INTEGER NOT NULL DEFAULT 0,
            currentStreakDays INTEGER NOT NULL DEFAULT 0,
            bestStreakDays INTEGER NOT NULL DEFAULT 0,
            lastStreakDate TEXT NOT NULL DEFAULT '',
            streakFreezes INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS app_settings (
            id INTEGER PRIMARY KEY,
            dayStartMinutes INTEGER NOT NULL DEFAULT 480,
            dayEndMinutes INTEGER NOT NULL DEFAULT 1290,
            defaultFocusMinutes INTEGER NOT NULL DEFAULT 25,
            notificationsEnabled INTEGER NOT NULL DEFAULT 1,
            moodNudgesEnabled INTEGER NOT NULL DEFAULT 1,
            taskRemindersEnabled INTEGER NOT NULL DEFAULT 1,
            reminderLeadMinutes INTEGER NOT NULL DEFAULT 10,
            autoSyncCalendarsEnabled INTEGER NOT NULL DEFAULT 1,
            privacyMaskingEnabled INTEGER NOT NULL DEFAULT 0,
            onboardingCompleted INTEGER NOT NULL DEFAULT 0,
            weeklyHoursCsv TEXT NOT NULL DEFAULT '',
            locationAwareRemindersEnabled INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS daily_rituals (
            dateString TEXT PRIMARY KEY,
            morningKickoffCompleted INTEGER NOT NULL DEFAULT 0,
            eveningWrapupCompleted INTEGER NOT NULL DEFAULT 0,
            intention TEXT NOT NULL DEFAULT '',
            reflection TEXT NOT NULL DEFAULT ''
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS companion_pairing (
            id INTEGER PRIMARY KEY,
            pairingCode TEXT NOT NULL DEFAULT '',
            myName TEXT NOT NULL DEFAULT '',
            partnerName TEXT NOT NULL DEFAULT '',
            partnerDateString TEXT NOT NULL DEFAULT '',
            partnerCompleted INTEGER NOT NULL DEFAULT 0,
            partnerTotal INTEGER NOT NULL DEFAULT 0,
            partnerOverdue INTEGER NOT NULL DEFAULT 0,
            partnerProgress INTEGER NOT NULL DEFAULT 0,
            partnerUpdatedAtMillis INTEGER NOT NULL DEFAULT 0,
            partnerStreakDays INTEGER NOT NULL DEFAULT 0,
            partnerStreakFreezes INTEGER NOT NULL DEFAULT 0,
            partnerKeptDaysThisWeek INTEGER NOT NULL DEFAULT 0,
            isActive INTEGER NOT NULL DEFAULT 1,
            createdAtMillis INTEGER NOT NULL DEFAULT 0,
            myDateString TEXT NOT NULL DEFAULT '',
            myCompleted INTEGER NOT NULL DEFAULT 0,
            myTotal INTEGER NOT NULL DEFAULT 0,
            myOverdue INTEGER NOT NULL DEFAULT 0,
            myProgress INTEGER NOT NULL DEFAULT 0,
            myUpdatedAtMillis INTEGER NOT NULL DEFAULT 0,
            myStreakDays INTEGER NOT NULL DEFAULT 0,
            sharingLevel TEXT NOT NULL DEFAULT 'BUSY',
            quietHoursEnabled INTEGER NOT NULL DEFAULT 1,
            quietStartMinutes INTEGER NOT NULL DEFAULT 1320,
            quietEndMinutes INTEGER NOT NULL DEFAULT 420,
            partnerUtcOffsetMinutes INTEGER NOT NULL DEFAULT 0,
            partnerBusyJson TEXT NOT NULL DEFAULT '',
            partnerQuietEnabled INTEGER NOT NULL DEFAULT 1,
            partnerQuietStartMinutes INTEGER NOT NULL DEFAULT 1320,
            partnerQuietEndMinutes INTEGER NOT NULL DEFAULT 420,
            partnerFocusUntilMinutes INTEGER NOT NULL DEFAULT -1,
            sharedStreakDays INTEGER NOT NULL DEFAULT 0,
            sharedFreezes INTEGER NOT NULL DEFAULT 0,
            sharedStreakLastDate TEXT NOT NULL DEFAULT '',
            sharedDays INTEGER NOT NULL DEFAULT 0,
            carriedDays INTEGER NOT NULL DEFAULT 0,
            jarSeeds INTEGER NOT NULL DEFAULT 0,
            myJarContribution INTEGER NOT NULL DEFAULT 0,
            partnerJarContribution INTEGER NOT NULL DEFAULT 0,
            nudgesSentOnDate TEXT NOT NULL DEFAULT '',
            nudgesSentToday INTEGER NOT NULL DEFAULT 0,
            lastNudgeAtMillis INTEGER NOT NULL DEFAULT 0
        );
        """)

        // The pair grew a great deal after the first builds shipped -- a joint streak, a jar, the
        // other person's clock. Added rather than recreated, so an existing pairing survives.
        for column in [
            "isActive INTEGER NOT NULL DEFAULT 1",
            "createdAtMillis INTEGER NOT NULL DEFAULT 0",
            "myDateString TEXT NOT NULL DEFAULT ''",
            "myCompleted INTEGER NOT NULL DEFAULT 0",
            "myTotal INTEGER NOT NULL DEFAULT 0",
            "myOverdue INTEGER NOT NULL DEFAULT 0",
            "myProgress INTEGER NOT NULL DEFAULT 0",
            "myUpdatedAtMillis INTEGER NOT NULL DEFAULT 0",
            "myStreakDays INTEGER NOT NULL DEFAULT 0",
            "sharingLevel TEXT NOT NULL DEFAULT 'BUSY'",
            "quietHoursEnabled INTEGER NOT NULL DEFAULT 1",
            "quietStartMinutes INTEGER NOT NULL DEFAULT 1320",
            "quietEndMinutes INTEGER NOT NULL DEFAULT 420",
            "partnerUtcOffsetMinutes INTEGER NOT NULL DEFAULT 0",
            "partnerBusyJson TEXT NOT NULL DEFAULT ''",
            "partnerQuietEnabled INTEGER NOT NULL DEFAULT 1",
            "partnerQuietStartMinutes INTEGER NOT NULL DEFAULT 1320",
            "partnerQuietEndMinutes INTEGER NOT NULL DEFAULT 420",
            "partnerFocusUntilMinutes INTEGER NOT NULL DEFAULT -1",
            "sharedStreakDays INTEGER NOT NULL DEFAULT 0",
            "sharedFreezes INTEGER NOT NULL DEFAULT 0",
            "sharedStreakLastDate TEXT NOT NULL DEFAULT ''",
            "sharedDays INTEGER NOT NULL DEFAULT 0",
            "carriedDays INTEGER NOT NULL DEFAULT 0",
            "jarSeeds INTEGER NOT NULL DEFAULT 0",
            "myJarContribution INTEGER NOT NULL DEFAULT 0",
            "partnerJarContribution INTEGER NOT NULL DEFAULT 0",
            "nudgesSentOnDate TEXT NOT NULL DEFAULT ''",
            "nudgesSentToday INTEGER NOT NULL DEFAULT 0",
            "lastNudgeAtMillis INTEGER NOT NULL DEFAULT 0"
        ] {
            addColumn(table: "companion_pairing", definition: column)
        }

        // Milestones the pair reached, kept once each. Detected from real days only; there is no
        // writer here that invents one to fill the shelf.
        exec("""
        CREATE TABLE IF NOT EXISTS shared_memories (
            kind TEXT PRIMARY KEY,
            pairingCode TEXT NOT NULL DEFAULT '',
            dateString TEXT NOT NULL DEFAULT '',
            caption TEXT NOT NULL DEFAULT '',
            keptAtMillis INTEGER NOT NULL DEFAULT 0
        );
        """)

        // Offers to take something off the other's day. Cached so one is visible before the
        // network answers, and so declining is instant. The server row is still the record.
        exec("""
        CREATE TABLE IF NOT EXISTS handoffs (
            id TEXT PRIMARY KEY,
            pairingCode TEXT NOT NULL DEFAULT '',
            isMine INTEGER NOT NULL DEFAULT 0,
            fromName TEXT NOT NULL DEFAULT '',
            title TEXT NOT NULL DEFAULT '',
            category TEXT NOT NULL DEFAULT 'Home',
            durationMinutes INTEGER NOT NULL DEFAULT 0,
            dateString TEXT NOT NULL DEFAULT '',
            note TEXT NOT NULL DEFAULT '',
            state TEXT NOT NULL DEFAULT 'OFFERED',
            createdAtMillis INTEGER NOT NULL DEFAULT 0
        );
        """)

        // The event key is the primary key, which is the whole mechanism: a second insert for the
        // same event changes nothing, and the caller can tell "this just happened" from "this has
        // already paid" without a read-then-write race in between.
        exec("""
        CREATE TABLE IF NOT EXISTS seed_ledger (
            eventKey TEXT PRIMARY KEY,
            seedsAwarded INTEGER NOT NULL,
            reason TEXT NOT NULL DEFAULT '',
            awardedAtMillis INTEGER NOT NULL DEFAULT 0
        );
        """)

        // Tables the shared PlannerStore does not need but the app does. Kept off that interface
        // deliberately: it describes what the shared *rules* require, and widening it would force
        // Android to reimplement things it already has in Room for no gain.
        exec("""
        CREATE TABLE IF NOT EXISTS day_wagers (
            dateString TEXT PRIMARY KEY,
            stakedSeeds INTEGER NOT NULL,
            blocksAtStake INTEGER NOT NULL,
            placedAtMillis INTEGER NOT NULL DEFAULT 0,
            isSettled INTEGER NOT NULL DEFAULT 0,
            wasWon INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS earned_badges (
            badgeId TEXT PRIMARY KEY,
            earnedOnDate TEXT NOT NULL,
            earnedAtMillis INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS day_templates (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            name TEXT NOT NULL,
            capturedFromDate TEXT NOT NULL DEFAULT '',
            createdAtMillis INTEGER NOT NULL DEFAULT 0,
            lastUsedAtMillis INTEGER NOT NULL DEFAULT 0,
            timesUsed INTEGER NOT NULL DEFAULT 0,
            isPartial INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS day_template_blocks (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            templateId INTEGER NOT NULL,
            title TEXT NOT NULL,
            category TEXT NOT NULL DEFAULT 'Work',
            startTimeMinutes INTEGER NOT NULL,
            durationMinutes INTEGER NOT NULL,
            hasFixedTime INTEGER NOT NULL DEFAULT 1,
            energyLevel TEXT NOT NULL DEFAULT 'HIGH_DEEP',
            location TEXT NOT NULL DEFAULT '',
            travelTimeMinutes INTEGER NOT NULL DEFAULT 0,
            travelMode TEXT NOT NULL DEFAULT 'DRIVING',
            returnsHomeAfter INTEGER NOT NULL DEFAULT 0,
            isMeeting INTEGER NOT NULL DEFAULT 0,
            notes TEXT NOT NULL DEFAULT ''
        );
        """)

        exec("""
        CREATE TABLE IF NOT EXISTS saved_places (
            id INTEGER PRIMARY KEY AUTOINCREMENT,
            label TEXT NOT NULL,
            address TEXT NOT NULL DEFAULT '',
            latitude REAL NOT NULL DEFAULT 0,
            longitude REAL NOT NULL DEFAULT 0,
            sortOrder INTEGER NOT NULL DEFAULT 0
        );
        """)

        exec("CREATE INDEX IF NOT EXISTS idx_tasks_date ON task_blocks(dateString);")
        exec("CREATE INDEX IF NOT EXISTS idx_items_parent ON block_items(parentTaskId);")
    }

    /// Adds a column that a newer version of the app needs, leaving an up-to-date table alone.
    ///
    /// SQLite has no `ADD COLUMN IF NOT EXISTS`, and the failure when the column is already there
    /// is the expected case on every launch after the first, so it is checked for rather than
    /// attempted blind.
    private func addColumn(table: String, definition: String) {
        guard let name = definition.split(separator: " ").first.map(String.init) else { return }
        let existing = query("PRAGMA table_info(\(table));") { $0.text("name") }
        guard !existing.contains(name) else { return }
        exec("ALTER TABLE \(table) ADD COLUMN \(definition);")
    }

    // MARK: - Tasks

    func readTasks() -> [TaskBlockEntity] {
        query("SELECT * FROM task_blocks ORDER BY dateString, startTimeMinutes") { row in
            TaskBlockEntity(
                id: row.int64("id"),
                title: row.text("title"),
                description: row.text("description"),
                category: row.text("category"),
                dateString: row.text("dateString"),
                startTimeMinutes: row.int32("startTimeMinutes"),
                durationMinutes: row.int32("durationMinutes"),
                hasFixedTime: row.bool("hasFixedTime"),
                isDurationEstimated: row.bool("isDurationEstimated"),
                isCompleted: row.bool("isCompleted"),
                isPinned: row.bool("isPinned"),
                isDefensiveLocked: row.bool("isDefensiveLocked"),
                energyLevel: row.text("energyLevel"),
                timeOfDayPreference: row.text("timeOfDayPreference"),
                bufferMinutes: row.int32("bufferMinutes"),
                calendarSource: row.text("calendarSource"),
                externalUid: row.text("externalUid"),
                calendarSubscriptionId: row.int64("calendarSubscriptionId"),
                isBacklog: row.bool("isBacklog"),
                actualMinutesSpent: row.int32("actualMinutesSpent"),
                notes: row.text("notes"),
                isSplitSubtask: row.bool("isSplitSubtask"),
                parentTaskId: row.optionalInt64("parentTaskId").map(KotlinLong.init),
                location: row.text("location"),
                originLocation: row.text("originLocation"),
                travelTimeMinutes: row.int32("travelTimeMinutes"),
                travelMode: row.text("travelMode"),
                leaveAlertMinutes: row.int32("leaveAlertMinutes"),
                isMeeting: row.bool("isMeeting"),
                returnsHomeAfter: row.bool("returnsHomeAfter"),
                wasAutoSettled: row.bool("wasAutoSettled"),
                recurrenceRule: row.text("recurrenceRule"),
                recurrenceParentId: row.int64("recurrenceParentId"),
                recurrenceEndDate: row.text("recurrenceEndDate"),
                recurrenceExceptionsCsv: row.text("recurrenceExceptionsCsv"),
                latitude: row.optionalDouble("latitude").map(KotlinDouble.init),
                longitude: row.optionalDouble("longitude").map(KotlinDouble.init),
                formattedAddress: row.optionalText("formattedAddress"),
                distanceKm: row.optionalDouble("distanceKm").map(KotlinDouble.init)
            )
        }
    }

    func upsertTasks(_ tasks: [TaskBlockEntity]) {
        exec("BEGIN TRANSACTION;")
        for task in tasks {
            let sql = """
            INSERT OR REPLACE INTO task_blocks (
                \(task.id == 0 ? "" : "id, ")title, description, category, dateString,
                startTimeMinutes, durationMinutes, hasFixedTime, isDurationEstimated, isCompleted,
                isPinned, isDefensiveLocked, energyLevel, timeOfDayPreference, bufferMinutes,
                calendarSource, externalUid, calendarSubscriptionId, isBacklog, actualMinutesSpent,
                notes, isSplitSubtask, parentTaskId, location, originLocation, travelTimeMinutes,
                travelMode, leaveAlertMinutes, isMeeting, returnsHomeAfter, wasAutoSettled,
                recurrenceRule, recurrenceParentId, recurrenceEndDate, recurrenceExceptionsCsv,
                latitude, longitude, formattedAddress, distanceKm
            ) VALUES (\(task.id == 0 ? "" : "?, ")?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """
            var statement: OpaquePointer?
            guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { continue }
            var index: Int32 = 1
            // A new row leaves the id out entirely so SQLite assigns one; an existing row carries
            // its own, which is what makes this an upsert rather than a duplicate.
            if task.id != 0 { bind(statement, &index, task.id) }
            bind(statement, &index, task.title)
            bind(statement, &index, task.description_)
            bind(statement, &index, task.category)
            bind(statement, &index, task.dateString)
            bind(statement, &index, task.startTimeMinutes)
            bind(statement, &index, task.durationMinutes)
            bind(statement, &index, task.hasFixedTime)
            bind(statement, &index, task.isDurationEstimated)
            bind(statement, &index, task.isCompleted)
            bind(statement, &index, task.isPinned)
            bind(statement, &index, task.isDefensiveLocked)
            bind(statement, &index, task.energyLevel)
            bind(statement, &index, task.timeOfDayPreference)
            bind(statement, &index, task.bufferMinutes)
            bind(statement, &index, task.calendarSource)
            bind(statement, &index, task.externalUid)
            bind(statement, &index, task.calendarSubscriptionId)
            bind(statement, &index, task.isBacklog)
            bind(statement, &index, task.actualMinutesSpent)
            bind(statement, &index, task.notes)
            bind(statement, &index, task.isSplitSubtask)
            bind(statement, &index, task.parentTaskId?.int64Value)
            bind(statement, &index, task.location)
            bind(statement, &index, task.originLocation)
            bind(statement, &index, task.travelTimeMinutes)
            bind(statement, &index, task.travelMode)
            bind(statement, &index, task.leaveAlertMinutes)
            bind(statement, &index, task.isMeeting)
            bind(statement, &index, task.returnsHomeAfter)
            bind(statement, &index, task.wasAutoSettled)
            bind(statement, &index, task.recurrenceRule)
            bind(statement, &index, task.recurrenceParentId)
            bind(statement, &index, task.recurrenceEndDate)
            bind(statement, &index, task.recurrenceExceptionsCsv)
            bind(statement, &index, task.latitude?.doubleValue)
            bind(statement, &index, task.longitude?.doubleValue)
            bind(statement, &index, task.formattedAddress)
            bind(statement, &index, task.distanceKm?.doubleValue)
            sqlite3_step(statement)
            sqlite3_finalize(statement)
        }
        exec("COMMIT;")
    }

    func deleteTask(_ id: Int64) { exec("DELETE FROM task_blocks WHERE id = \(id);") }

    // MARK: - Block items

    func readItems() -> [BlockItemEntity] {
        query("SELECT * FROM block_items ORDER BY parentTaskId, orderIndex") { row in
            BlockItemEntity(
                id: row.int64("id"),
                parentTaskId: row.int64("parentTaskId"),
                title: row.text("title"),
                isDone: row.bool("isDone"),
                orderIndex: row.int32("orderIndex"),
                durationMinutes: row.int32("durationMinutes"),
                startTimeMinutes: row.int32("startTimeMinutes"),
                hasFixedTime: row.bool("hasFixedTime"),
                location: row.text("location"),
                travelTimeMinutes: row.int32("travelTimeMinutes"),
                travelMode: row.text("travelMode"),
                latitude: row.optionalDouble("latitude").map(KotlinDouble.init),
                longitude: row.optionalDouble("longitude").map(KotlinDouble.init),
                formattedAddress: row.optionalText("formattedAddress")
            )
        }
    }

    func deleteItems(forTask taskId: Int64) {
        exec("DELETE FROM block_items WHERE parentTaskId = \(taskId);")
    }

    /// Replaces a block's items wholesale, exactly as the Android DAO does.
    ///
    /// Ids the caller kept are preserved; anything at or below zero is a placeholder from an
    /// editor and gets a real one. Writing a placeholder as a key would let two blocks both claim
    /// `-1` and have the second overwrite the first.
    func replaceItems(taskId: Int64, items: [BlockItemEntity]) {
        exec("BEGIN TRANSACTION;")
        deleteItems(forTask: taskId)
        for (position, item) in items.enumerated() {
            let sql = """
            INSERT OR REPLACE INTO block_items
                (\(item.id > 0 ? "id, " : "")parentTaskId, title, isDone, orderIndex,
                 durationMinutes, startTimeMinutes, hasFixedTime, location, travelTimeMinutes,
                 travelMode, latitude, longitude, formattedAddress)
            VALUES (\(item.id > 0 ? "?, " : "")?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """
            var statement: OpaquePointer?
            guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { continue }
            var index: Int32 = 1
            if item.id > 0 { bind(statement, &index, item.id) }
            bind(statement, &index, taskId)
            bind(statement, &index, item.title)
            bind(statement, &index, item.isDone)
            bind(statement, &index, Int32(position))
            bind(statement, &index, item.durationMinutes)
            bind(statement, &index, item.startTimeMinutes)
            bind(statement, &index, item.hasFixedTime)
            bind(statement, &index, item.location)
            bind(statement, &index, item.travelTimeMinutes)
            bind(statement, &index, item.travelMode)
            bind(statement, &index, item.latitude?.doubleValue)
            bind(statement, &index, item.longitude?.doubleValue)
            bind(statement, &index, item.formattedAddress)
            sqlite3_step(statement)
            sqlite3_finalize(statement)
        }
        exec("COMMIT;")
    }

    // MARK: - Singletons

    func readProfile() -> MascotProfileEntity? {
        query("SELECT * FROM mascot_profile WHERE id = 0 LIMIT 1") { row in
            MascotProfileEntity(
                id: row.int32("id"),
                name: row.text("name"),
                hasBeenNamed: row.bool("hasBeenNamed"),
                level: row.int32("level"),
                currentXp: row.int32("currentXp"),
                xpToNextLevel: row.int32("xpToNextLevel"),
                seedsAvailable: row.int32("seedsAvailable"),
                totalSeedsHarvested: row.int32("totalSeedsHarvested"),
                goldenSeeds: row.int32("goldenSeeds"),
                totalGoldenSeedsHarvested: row.int32("totalGoldenSeedsHarvested"),
                autopilotEnergy: row.float("autopilotEnergy"),
                lastFedTimestamp: row.int64("lastFedTimestamp"),
                currentStreakDays: row.int32("currentStreakDays"),
                bestStreakDays: row.int32("bestStreakDays"),
                lastStreakDate: row.text("lastStreakDate"),
                streakFreezes: row.int32("streakFreezes")
            )
        }.first
    }

    func saveProfile(_ profile: MascotProfileEntity) {
        exec("""
        INSERT OR REPLACE INTO mascot_profile
            (id, name, hasBeenNamed, level, currentXp, xpToNextLevel, seedsAvailable,
             totalSeedsHarvested, goldenSeeds, totalGoldenSeedsHarvested, autopilotEnergy,
             lastFedTimestamp, currentStreakDays, bestStreakDays, lastStreakDate, streakFreezes)
        VALUES (0, '\(escapeText(profile.name))', \(profile.hasBeenNamed ? 1 : 0), \(profile.level),
                \(profile.currentXp), \(profile.xpToNextLevel), \(profile.seedsAvailable),
                \(profile.totalSeedsHarvested), \(profile.goldenSeeds),
                \(profile.totalGoldenSeedsHarvested), \(profile.autopilotEnergy),
                \(profile.lastFedTimestamp), \(profile.currentStreakDays),
                \(profile.bestStreakDays), '\(escapeText(profile.lastStreakDate))',
                \(profile.streakFreezes));
        """)
    }

    func readSettings() -> AppSettingsEntity? {
        query("SELECT * FROM app_settings WHERE id = 0 LIMIT 1") { row in
            AppSettingsEntity(
                id: row.int32("id"),
                dayStartMinutes: row.int32("dayStartMinutes"),
                dayEndMinutes: row.int32("dayEndMinutes"),
                defaultFocusMinutes: row.int32("defaultFocusMinutes"),
                notificationsEnabled: row.bool("notificationsEnabled"),
                moodNudgesEnabled: row.bool("moodNudgesEnabled"),
                taskRemindersEnabled: row.bool("taskRemindersEnabled"),
                reminderLeadMinutes: row.int32("reminderLeadMinutes"),
                autoSyncCalendarsEnabled: row.bool("autoSyncCalendarsEnabled"),
                privacyMaskingEnabled: row.bool("privacyMaskingEnabled"),
                onboardingCompleted: row.bool("onboardingCompleted"),
                weeklyHoursCsv: row.text("weeklyHoursCsv"),
                locationAwareRemindersEnabled: row.bool("locationAwareRemindersEnabled")
            )
        }.first
    }

    func saveSettings(_ settings: AppSettingsEntity) {
        exec("""
        INSERT OR REPLACE INTO app_settings
            (id, dayStartMinutes, dayEndMinutes, defaultFocusMinutes, notificationsEnabled,
             moodNudgesEnabled, taskRemindersEnabled, reminderLeadMinutes, autoSyncCalendarsEnabled,
             privacyMaskingEnabled, onboardingCompleted, weeklyHoursCsv, locationAwareRemindersEnabled)
        VALUES (0, \(settings.dayStartMinutes), \(settings.dayEndMinutes),
                \(settings.defaultFocusMinutes), \(settings.notificationsEnabled ? 1 : 0),
                \(settings.moodNudgesEnabled ? 1 : 0), \(settings.taskRemindersEnabled ? 1 : 0),
                \(settings.reminderLeadMinutes), \(settings.autoSyncCalendarsEnabled ? 1 : 0),
                \(settings.privacyMaskingEnabled ? 1 : 0), \(settings.onboardingCompleted ? 1 : 0),
                '\(escapeText(settings.weeklyHoursCsv))',
                \(settings.locationAwareRemindersEnabled ? 1 : 0));
        """)
    }

    func readRitual(_ dateString: String) -> DailyRitualEntity? {
        query("SELECT * FROM daily_rituals WHERE dateString = '\(escapeText(dateString))' LIMIT 1") { row in
            DailyRitualEntity(
                dateString: row.text("dateString"),
                morningKickoffCompleted: row.bool("morningKickoffCompleted"),
                eveningWrapupCompleted: row.bool("eveningWrapupCompleted"),
                intention: row.text("intention"),
                reflection: row.text("reflection")
            )
        }.first
    }

    func saveRitual(_ ritual: DailyRitualEntity) {
        exec("""
        INSERT OR REPLACE INTO daily_rituals
            (dateString, morningKickoffCompleted, eveningWrapupCompleted, intention, reflection)
        VALUES ('\(escapeText(ritual.dateString))', \(ritual.morningKickoffCompleted ? 1 : 0),
                \(ritual.eveningWrapupCompleted ? 1 : 0), '\(escapeText(ritual.intention))',
                '\(escapeText(ritual.reflection))');
        """)
    }

    /// The pairing, with everything the pair own between them.
    ///
    /// Every field the Kotlin entity declares is read back. A partial read would look harmless and
    /// then quietly reset the joint streak on the next save, because saving writes the whole row.
    func readPairing() -> CompanionPairingEntity? {
        query("SELECT * FROM companion_pairing WHERE id = 0 LIMIT 1") { row in
            CompanionPairingEntity(
                pairingCode: row.text("pairingCode"),
                myName: row.text("myName"),
                partnerName: row.text("partnerName"),
                isActive: row.bool("isActive"),
                createdAtMillis: row.int64("createdAtMillis"),
                myDateString: row.text("myDateString"),
                myCompleted: row.int32("myCompleted"),
                myTotal: row.int32("myTotal"),
                myOverdue: row.int32("myOverdue"),
                myProgress: row.int32("myProgress"),
                myUpdatedAtMillis: row.int64("myUpdatedAtMillis"),
                myStreakDays: row.int32("myStreakDays"),
                partnerDateString: row.text("partnerDateString"),
                partnerCompleted: row.int32("partnerCompleted"),
                partnerTotal: row.int32("partnerTotal"),
                partnerOverdue: row.int32("partnerOverdue"),
                partnerProgress: row.int32("partnerProgress"),
                partnerUpdatedAtMillis: row.int64("partnerUpdatedAtMillis"),
                partnerStreakDays: row.int32("partnerStreakDays"),
                partnerStreakFreezes: row.int32("partnerStreakFreezes"),
                partnerKeptDaysThisWeek: row.int32("partnerKeptDaysThisWeek"),
                sharingLevel: row.text("sharingLevel"),
                quietHoursEnabled: row.bool("quietHoursEnabled"),
                quietStartMinutes: row.int32("quietStartMinutes"),
                quietEndMinutes: row.int32("quietEndMinutes"),
                partnerUtcOffsetMinutes: row.int32("partnerUtcOffsetMinutes"),
                partnerBusyJson: row.text("partnerBusyJson"),
                partnerQuietEnabled: row.bool("partnerQuietEnabled"),
                partnerQuietStartMinutes: row.int32("partnerQuietStartMinutes"),
                partnerQuietEndMinutes: row.int32("partnerQuietEndMinutes"),
                partnerFocusUntilMinutes: row.int32("partnerFocusUntilMinutes"),
                sharedStreakDays: row.int32("sharedStreakDays"),
                sharedFreezes: row.int32("sharedFreezes"),
                sharedStreakLastDate: row.text("sharedStreakLastDate"),
                sharedDays: row.int32("sharedDays"),
                carriedDays: row.int32("carriedDays"),
                jarSeeds: row.int32("jarSeeds"),
                myJarContribution: row.int32("myJarContribution"),
                partnerJarContribution: row.int32("partnerJarContribution"),
                nudgesSentOnDate: row.text("nudgesSentOnDate"),
                nudgesSentToday: row.int32("nudgesSentToday"),
                lastNudgeAtMillis: row.int64("lastNudgeAtMillis")
            )
        }.first
    }

    func savePairing(_ pairing: CompanionPairingEntity) {
        let sql = """
        INSERT OR REPLACE INTO companion_pairing
            (id, pairingCode, myName, partnerName, isActive, createdAtMillis,
             myDateString, myCompleted, myTotal, myOverdue, myProgress, myUpdatedAtMillis,
             myStreakDays, partnerDateString, partnerCompleted, partnerTotal, partnerOverdue,
             partnerProgress, partnerUpdatedAtMillis, partnerStreakDays, partnerStreakFreezes,
             partnerKeptDaysThisWeek, sharingLevel, quietHoursEnabled, quietStartMinutes,
             quietEndMinutes, partnerUtcOffsetMinutes, partnerBusyJson, partnerQuietEnabled,
             partnerQuietStartMinutes, partnerQuietEndMinutes, partnerFocusUntilMinutes,
             sharedStreakDays, sharedFreezes, sharedStreakLastDate, sharedDays, carriedDays,
             jarSeeds, myJarContribution, partnerJarContribution, nudgesSentOnDate,
             nudgesSentToday, lastNudgeAtMillis)
        VALUES (0, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?,
                ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
        """
        var statement: OpaquePointer?
        guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { return }
        var index: Int32 = 1
        bind(statement, &index, pairing.pairingCode)
        bind(statement, &index, pairing.myName)
        bind(statement, &index, pairing.partnerName)
        bind(statement, &index, pairing.isActive)
        bind(statement, &index, pairing.createdAtMillis)
        bind(statement, &index, pairing.myDateString)
        bind(statement, &index, pairing.myCompleted)
        bind(statement, &index, pairing.myTotal)
        bind(statement, &index, pairing.myOverdue)
        bind(statement, &index, pairing.myProgress)
        bind(statement, &index, pairing.myUpdatedAtMillis)
        bind(statement, &index, pairing.myStreakDays)
        bind(statement, &index, pairing.partnerDateString)
        bind(statement, &index, pairing.partnerCompleted)
        bind(statement, &index, pairing.partnerTotal)
        bind(statement, &index, pairing.partnerOverdue)
        bind(statement, &index, pairing.partnerProgress)
        bind(statement, &index, pairing.partnerUpdatedAtMillis)
        bind(statement, &index, pairing.partnerStreakDays)
        bind(statement, &index, pairing.partnerStreakFreezes)
        bind(statement, &index, pairing.partnerKeptDaysThisWeek)
        bind(statement, &index, pairing.sharingLevel)
        bind(statement, &index, pairing.quietHoursEnabled)
        bind(statement, &index, pairing.quietStartMinutes)
        bind(statement, &index, pairing.quietEndMinutes)
        bind(statement, &index, pairing.partnerUtcOffsetMinutes)
        bind(statement, &index, pairing.partnerBusyJson)
        bind(statement, &index, pairing.partnerQuietEnabled)
        bind(statement, &index, pairing.partnerQuietStartMinutes)
        bind(statement, &index, pairing.partnerQuietEndMinutes)
        bind(statement, &index, pairing.partnerFocusUntilMinutes)
        bind(statement, &index, pairing.sharedStreakDays)
        bind(statement, &index, pairing.sharedFreezes)
        bind(statement, &index, pairing.sharedStreakLastDate)
        bind(statement, &index, pairing.sharedDays)
        bind(statement, &index, pairing.carriedDays)
        bind(statement, &index, pairing.jarSeeds)
        bind(statement, &index, pairing.myJarContribution)
        bind(statement, &index, pairing.partnerJarContribution)
        bind(statement, &index, pairing.nudgesSentOnDate)
        bind(statement, &index, pairing.nudgesSentToday)
        bind(statement, &index, pairing.lastNudgeAtMillis)
        sqlite3_step(statement)
        sqlite3_finalize(statement)
    }

    func clearPairing() { exec("DELETE FROM companion_pairing;") }

    // MARK: - What the pair keep

    func readMemories() -> [SharedMemoryEntity] {
        query("SELECT * FROM shared_memories ORDER BY keptAtMillis ASC") { row in
            SharedMemoryEntity(
                kind: row.text("kind"),
                pairingCode: row.text("pairingCode"),
                dateString: row.text("dateString"),
                caption: row.text("caption"),
                keptAtMillis: row.int64("keptAtMillis")
            )
        }
    }

    /// Kept once each. The second sighting of the same milestone is expected, not an error --
    /// both phones may notice the same seven-day streak on the same evening.
    func keepMemories(_ memories: [SharedMemoryEntity]) {
        for memory in memories {
            let sql = """
            INSERT OR IGNORE INTO shared_memories
                (kind, pairingCode, dateString, caption, keptAtMillis)
            VALUES (?, ?, ?, ?, ?);
            """
            var statement: OpaquePointer?
            guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { continue }
            var index: Int32 = 1
            bind(statement, &index, memory.kind)
            bind(statement, &index, memory.pairingCode)
            bind(statement, &index, memory.dateString)
            bind(statement, &index, memory.caption)
            bind(statement, &index, memory.keptAtMillis)
            sqlite3_step(statement)
            sqlite3_finalize(statement)
        }
    }

    func readOpenHandoffs() -> [HandoffEntity] {
        query("SELECT * FROM handoffs WHERE state = 'OFFERED' ORDER BY createdAtMillis DESC") { row in
            HandoffEntity(
                id: row.text("id"),
                pairingCode: row.text("pairingCode"),
                isMine: row.bool("isMine"),
                fromName: row.text("fromName"),
                title: row.text("title"),
                category: row.text("category"),
                durationMinutes: row.int32("durationMinutes"),
                dateString: row.text("dateString"),
                note: row.text("note"),
                state: row.text("state"),
                createdAtMillis: row.int64("createdAtMillis")
            )
        }
    }

    func saveHandoffs(_ handoffs: [HandoffEntity]) {
        for offer in handoffs {
            let sql = """
            INSERT OR REPLACE INTO handoffs
                (id, pairingCode, isMine, fromName, title, category, durationMinutes,
                 dateString, note, state, createdAtMillis)
            VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?);
            """
            var statement: OpaquePointer?
            guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { continue }
            var index: Int32 = 1
            bind(statement, &index, offer.id)
            bind(statement, &index, offer.pairingCode)
            bind(statement, &index, offer.isMine)
            bind(statement, &index, offer.fromName)
            bind(statement, &index, offer.title)
            bind(statement, &index, offer.category)
            bind(statement, &index, offer.durationMinutes)
            bind(statement, &index, offer.dateString)
            bind(statement, &index, offer.note)
            bind(statement, &index, offer.state)
            bind(statement, &index, offer.createdAtMillis)
            sqlite3_step(statement)
            sqlite3_finalize(statement)
        }
    }

    func setHandoffState(id: String, state: String) {
        exec("UPDATE handoffs SET state = '\(escapeText(state))' WHERE id = '\(escapeText(id))';")
    }

    // MARK: - Ledger

    /// True when this call is the one that actually paid.
    func insertLedgerIfNew(_ eventKey: String, _ seeds: Int32, _ reason: String) -> Bool {
        let before = sqlite3_total_changes(handle)
        exec("""
        INSERT OR IGNORE INTO seed_ledger (eventKey, seedsAwarded, reason, awardedAtMillis)
        VALUES ('\(escapeText(eventKey))', \(seeds), '\(escapeText(reason))',
                \(Int64(Date().timeIntervalSince1970 * 1000)));
        """)
        return sqlite3_total_changes(handle) > before
    }

    /// Reclaims an award, returning how many seeds it was worth. Zero when there was none.
    func deleteLedger(_ eventKey: String) -> Int32 {
        let amount = query("SELECT seedsAwarded FROM seed_ledger WHERE eventKey = '\(escapeText(eventKey))'") {
            $0.int32("seedsAwarded")
        }.first ?? 0
        exec("DELETE FROM seed_ledger WHERE eventKey = '\(escapeText(eventKey))';")
        return amount
    }

    // MARK: - Raw helpers

    fileprivate func exec(_ sql: String) {
        var error: UnsafeMutablePointer<Int8>?
        if sqlite3_exec(handle, sql, nil, nil, &error) != SQLITE_OK, let error {
            assertionFailure("SQL failed: \(String(cString: error))\n\(sql)")
            sqlite3_free(error)
        }
    }

    fileprivate func query<T>(_ sql: String, _ read: (Row) -> T) -> [T] {
        var statement: OpaquePointer?
        guard sqlite3_prepare_v2(handle, sql, -1, &statement, nil) == SQLITE_OK else { return [] }
        defer { sqlite3_finalize(statement) }

        var results: [T] = []
        while sqlite3_step(statement) == SQLITE_ROW {
            results.append(read(Row(statement: statement!)))
        }
        return results
    }

    /// Doubling a quote is SQLite's own escape. Used only for the singleton writes above, which
    /// are built as literals; everything with user text in bulk goes through bound parameters.
    fileprivate func escapeText(_ value: String) -> String { value.replacingOccurrences(of: "'", with: "''") }

    private func bind(_ statement: OpaquePointer?, _ index: inout Int32, _ value: String?) {
        if let value {
            sqlite3_bind_text(statement, index, value, -1, SQLITE_TRANSIENT)
        } else {
            sqlite3_bind_null(statement, index)
        }
        index += 1
    }

    private func bind(_ statement: OpaquePointer?, _ index: inout Int32, _ value: Int64?) {
        if let value { sqlite3_bind_int64(statement, index, value) } else { sqlite3_bind_null(statement, index) }
        index += 1
    }

    private func bind(_ statement: OpaquePointer?, _ index: inout Int32, _ value: Int32) {
        sqlite3_bind_int(statement, index, value)
        index += 1
    }

    private func bind(_ statement: OpaquePointer?, _ index: inout Int32, _ value: Bool) {
        sqlite3_bind_int(statement, index, value ? 1 : 0)
        index += 1
    }

    private func bind(_ statement: OpaquePointer?, _ index: inout Int32, _ value: Double?) {
        if let value { sqlite3_bind_double(statement, index, value) } else { sqlite3_bind_null(statement, index) }
        index += 1
    }
}


// MARK: - Wagers, badges, templates, places

extension SqliteDatabase {

    func readWager(_ dateString: String) -> DayWagerEntity? {
        query("SELECT * FROM day_wagers WHERE dateString = '\(escapeText(dateString))' LIMIT 1") { row in
            DayWagerEntity(
                dateString: row.text("dateString"),
                stakedSeeds: row.int32("stakedSeeds"),
                blocksAtStake: row.int32("blocksAtStake"),
                placedAtMillis: row.int64("placedAtMillis"),
                isSettled: row.bool("isSettled"),
                wasWon: row.bool("wasWon")
            )
        }.first
    }

    func saveWager(_ wager: DayWagerEntity) {
        exec("""
        INSERT OR REPLACE INTO day_wagers
            (dateString, stakedSeeds, blocksAtStake, placedAtMillis, isSettled, wasWon)
        VALUES ('\(escapeText(wager.dateString))', \(wager.stakedSeeds), \(wager.blocksAtStake),
                \(wager.placedAtMillis), \(wager.isSettled ? 1 : 0), \(wager.wasWon ? 1 : 0));
        """)
    }

    func unsettledWagersBefore(_ dateString: String) -> [DayWagerEntity] {
        query("SELECT * FROM day_wagers WHERE isSettled = 0 AND dateString < '\(escapeText(dateString))'") { row in
            DayWagerEntity(
                dateString: row.text("dateString"),
                stakedSeeds: row.int32("stakedSeeds"),
                blocksAtStake: row.int32("blocksAtStake"),
                placedAtMillis: row.int64("placedAtMillis"),
                isSettled: row.bool("isSettled"),
                wasWon: row.bool("wasWon")
            )
        }
    }

    func earnedBadgeIds() -> Set<String> {
        Set(query("SELECT badgeId FROM earned_badges") { $0.text("badgeId") })
    }

    func awardBadge(_ id: String, on date: String) {
        exec("""
        INSERT OR IGNORE INTO earned_badges (badgeId, earnedOnDate, earnedAtMillis)
        VALUES ('\(escapeText(id))', '\(escapeText(date))', \(Int64(Date().timeIntervalSince1970 * 1000)));
        """)
    }

    func readTemplates() -> [DayTemplateEntity] {
        query("SELECT * FROM day_templates ORDER BY lastUsedAtMillis DESC, createdAtMillis DESC") { row in
            DayTemplateEntity(
                id: row.int64("id"),
                name: row.text("name"),
                capturedFromDate: row.text("capturedFromDate"),
                createdAtMillis: row.int64("createdAtMillis"),
                lastUsedAtMillis: row.int64("lastUsedAtMillis"),
                timesUsed: row.int32("timesUsed"),
                isPartial: row.bool("isPartial")
            )
        }
    }

    func readTemplateBlocks(_ templateId: Int64) -> [DayTemplateBlockEntity] {
        query("SELECT * FROM day_template_blocks WHERE templateId = \(templateId) ORDER BY startTimeMinutes") { row in
            DayTemplateBlockEntity(
                id: row.int64("id"),
                templateId: row.int64("templateId"),
                title: row.text("title"),
                category: row.text("category"),
                startTimeMinutes: row.int32("startTimeMinutes"),
                durationMinutes: row.int32("durationMinutes"),
                hasFixedTime: row.bool("hasFixedTime"),
                energyLevel: row.text("energyLevel"),
                location: row.text("location"),
                travelTimeMinutes: row.int32("travelTimeMinutes"),
                travelMode: row.text("travelMode"),
                returnsHomeAfter: row.bool("returnsHomeAfter"),
                isMeeting: row.bool("isMeeting"),
                notes: row.text("notes")
            )
        }
    }

    /// Saves a template and its blocks together, replacing any previous contents.
    func saveTemplate(_ template: DayTemplateEntity, blocks: [DayTemplateBlockEntity]) {
        exec("BEGIN TRANSACTION;")
        exec("""
        INSERT INTO day_templates (name, capturedFromDate, createdAtMillis, lastUsedAtMillis, timesUsed, isPartial)
        VALUES ('\(escapeText(template.name))', '\(escapeText(template.capturedFromDate))',
                \(template.createdAtMillis), \(template.lastUsedAtMillis), \(template.timesUsed),
                \(template.isPartial ? 1 : 0));
        """)
        let newId = sqlite3_last_insert_rowid(handleForInsert)
        for block in blocks {
            exec("""
            INSERT INTO day_template_blocks
                (templateId, title, category, startTimeMinutes, durationMinutes, hasFixedTime,
                 energyLevel, location, travelTimeMinutes, travelMode, returnsHomeAfter, isMeeting, notes)
            VALUES (\(newId), '\(escapeText(block.title))', '\(escapeText(block.category))',
                    \(block.startTimeMinutes), \(block.durationMinutes), \(block.hasFixedTime ? 1 : 0),
                    '\(escapeText(block.energyLevel))', '\(escapeText(block.location))',
                    \(block.travelTimeMinutes), '\(escapeText(block.travelMode))',
                    \(block.returnsHomeAfter ? 1 : 0), \(block.isMeeting ? 1 : 0),
                    '\(escapeText(block.notes))');
            """)
        }
        exec("COMMIT;")
    }

    func markTemplateUsed(_ templateId: Int64) {
        exec("""
        UPDATE day_templates
           SET timesUsed = timesUsed + 1, lastUsedAtMillis = \(Int64(Date().timeIntervalSince1970 * 1000))
         WHERE id = \(templateId);
        """)
    }

    func deleteTemplate(_ templateId: Int64) {
        exec("BEGIN TRANSACTION;")
        exec("DELETE FROM day_template_blocks WHERE templateId = \(templateId);")
        exec("DELETE FROM day_templates WHERE id = \(templateId);")
        exec("COMMIT;")
    }

    func readSavedPlaces() -> [SavedPlace] {
        query("SELECT * FROM saved_places ORDER BY sortOrder, label") { row in
            SavedPlace(
                id: row.int64("id"),
                label: row.text("label"),
                address: row.text("address"),
                latitude: row.optionalDouble("latitude") ?? 0,
                longitude: row.optionalDouble("longitude") ?? 0
            )
        }
    }

    func savePlace(_ place: SavedPlace) {
        exec("""
        INSERT OR REPLACE INTO saved_places (\(place.id > 0 ? "id, " : "")label, address, latitude, longitude)
        VALUES (\(place.id > 0 ? "\(place.id), " : "")'\(escapeText(place.label))',
                '\(escapeText(place.address))', \(place.latitude), \(place.longitude));
        """)
    }

    func deletePlace(_ id: Int64) { exec("DELETE FROM saved_places WHERE id = \(id);") }
}

/// One row, read by column name so the reads survive a column being added in the middle.
fileprivate struct Row {
    let statement: OpaquePointer

    fileprivate func index(_ name: String) -> Int32? {
        let count = sqlite3_column_count(statement)
        for i in 0..<count where String(cString: sqlite3_column_name(statement, i)) == name {
            return i
        }
        return nil
    }

    func text(_ name: String) -> String { optionalText(name) ?? "" }

    func optionalText(_ name: String) -> String? {
        guard let i = index(name), let pointer = sqlite3_column_text(statement, i) else { return nil }
        return String(cString: pointer)
    }

    func int32(_ name: String) -> Int32 { index(name).map { sqlite3_column_int(statement, $0) } ?? 0 }
    func int64(_ name: String) -> Int64 { index(name).map { sqlite3_column_int64(statement, $0) } ?? 0 }
    func float(_ name: String) -> Float { Float(index(name).map { sqlite3_column_double(statement, $0) } ?? 0) }
    func bool(_ name: String) -> Bool { int32(name) != 0 }

    func optionalInt64(_ name: String) -> Int64? {
        guard let i = index(name), sqlite3_column_type(statement, i) != SQLITE_NULL else { return nil }
        return sqlite3_column_int64(statement, i)
    }

    func optionalDouble(_ name: String) -> Double? {
        guard let i = index(name), sqlite3_column_type(statement, i) != SQLITE_NULL else { return nil }
        return sqlite3_column_double(statement, i)
    }
}