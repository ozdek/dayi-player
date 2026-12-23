package app.dayiplayer

import android.os.Bundle
import androidx.test.runner.AndroidJUnitRunner
import app.dayiplayer.ui.FormFactor
import app.dayiplayer.ui.forcedFormFactor

/**
 * The TV tests also run on a phone emulator: they get the TV layout (landscape, remote keys) unless the
 * run asks for the phone screens with -Pandroid.testInstrumentationRunnerArguments.phone=true.
 */
class DayiPlayerTestRunner : AndroidJUnitRunner() {
    override fun onCreate(arguments: Bundle) {
        if (arguments.getString("phone") != "true") forcedFormFactor = FormFactor.TV
        app.dayiplayer.data.Reports.relay = "" // test runs are not daily users, and send no reports
        super.onCreate(arguments)
    }
}
