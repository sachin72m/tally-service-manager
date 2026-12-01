package com.tally.backgroundservice.config;

import com.tally.backgroundservice.model.Company;

import java.util.ArrayList;
import java.util.List;

/**
 * Your hardcoded starter list of companies.
 *
 * It is used ONLY on the very first run, when config/companies.json does not exist yet.
 * After that, companies are added/edited from the tray window and saved in companies.json,
 * so changing this file later has no effect on an existing installation.
 *
 * To start over with a new list: change this file, delete config/companies.json, restart.
 */
public final class DefaultCompanies {

    private DefaultCompanies() {
        // Utility class: no objects needed.
    }

    /** Returns the starter list. Replace these sample rows with your real companies. */
    public static List<Company> get() {
        List<Company> list = new ArrayList<>();

        //                       code    name                    Tally company number
        list.add(new Company("C001", "ABC Traders Pvt Ltd", "00001"));
        list.add(new Company("C002", "XYZ Industries",      "00002"));
        list.add(new Company("C003", "Shree Enterprises",   "00003"));
        // ... add the rest of your companies here (one line each)

        return list;
    }
}
