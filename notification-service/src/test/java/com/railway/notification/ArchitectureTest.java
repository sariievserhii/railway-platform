package com.railway.notification;

import com.railway.test.architecture.RailwayArchitecture;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;

/** The shared architecture rules (see {@link RailwayArchitecture}), checked against this service's main code. */
@AnalyzeClasses(packages = "com.railway.notification", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchTests railway = ArchTests.in(RailwayArchitecture.class);
}
