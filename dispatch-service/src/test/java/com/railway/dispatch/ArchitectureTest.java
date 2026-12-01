package com.railway.dispatch;

import com.railway.test.architecture.RailwayArchitecture;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.junit.ArchTests;
import com.tngtech.archunit.lang.ArchRule;

/** The shared architecture rules (see {@link RailwayArchitecture}), checked against this service's main code. */
@AnalyzeClasses(packages = "com.railway.dispatch", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchTests railway = ArchTests.in(RailwayArchitecture.class);

    /** Shared contracts only in adapters: the core uses its own types and domain events. */
    @ArchTest
    static final ArchRule publishedContractsOnlyInAdapters = RailwayArchitecture.publishedContractsOnlyInAdapters;
}
