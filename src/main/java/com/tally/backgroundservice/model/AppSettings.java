package com.tally.backgroundservice.model;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

/**
 * All settings that can be changed from the Settings tab.
 * Stored in config/settings.json.
 *
 * Every field has a default, so a missing or partly filled file still works.
 * Unknown fields in the file are ignored, so older/newer files never crash the app.
 */
@JsonIgnoreProperties(ignoreUnknown = true)
public class AppSettings {

    /** Full path of Tally.exe on the server. */
    public String tallyExePath = "D:\\dummy\\fake-tally.bat";  //"C:\\Program Files\\TallyPrime\\tally.exe";

    /** Path of the TDL file holding your function. Leave empty if it is already loaded via Tally.ini. */
    // public String tdlPath = "";

    /** Folder where the Tally company data is stored (example: Z:\Testing SCCI Project). Empty = not used. */
    public String dataPath = "";

    /** Name of the TDL function that is called with /ACTION:CALL:<functionName>. */
    public String functionName = "TestFunction";

    /** URL of the developer team's API that returns the ready company list. */
    public String apiUrl = "http://localhost:8000/ready.json";

    /** API key sent with every request to the list API (leave empty if not needed). */
    public String apiKey = "";

    /** Name of the HTTP header that carries the API key. Change it to match the API. */
    // public String apiKeyHeader = "X-API-Key";

    /** How often the API is checked, in minutes. */
    public int checkIntervalMinutes = 5;

    /** How many Tally instances run at the same time (one batch). */
    public int batchSize = 2;

    /** Maximum run time of one Tally instance, in minutes. After this it is killed. */
    public int timeoutMinutes = 30;

    /** Log files older than this many months are deleted automatically. */
    public int logRetentionMonths = 3;
}
