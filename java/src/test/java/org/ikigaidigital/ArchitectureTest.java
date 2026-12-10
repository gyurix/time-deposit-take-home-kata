package org.ikigaidigital;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.classes;
import static com.tngtech.archunit.library.Architectures.layeredArchitecture;

@AnalyzeClasses(packages = "org.ikigaidigital", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule entitiesDependOnNothingElse = classes().that().resideInAPackage("org.ikigaidigital.db.entities..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("org.ikigaidigital.db.entities..", "java..", "lombok..");

    @ArchTest
    static final ArchRule servicesDependOnlyOnCoreTypesAndDatabasePorts = classes().that()
            .resideInAPackage("org.ikigaidigital.services..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("org.ikigaidigital.services..",
                    "org.ikigaidigital.db.entities..", "org.ikigaidigital.db.repositories", "java..", "org.slf4j..", "lombok..");

    @ArchTest
    static final ArchRule databasePortsAreFrameworkFree = classes().that()
            .resideInAPackage("org.ikigaidigital.db.repositories")
            .should().onlyDependOnClassesThat().resideInAnyPackage("org.ikigaidigital.db.repositories",
                    "org.ikigaidigital.db.entities..", "org.ikigaidigital.services.dtos..", "java..");

    @ArchTest
    static final ArchRule layersAreUsedOnlyFromAbove = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Controllers").definedBy("org.ikigaidigital.controllers..")
            .layer("Responses").definedBy("org.ikigaidigital.responses..")
            .layer("Services").definedBy("org.ikigaidigital.services", "org.ikigaidigital.services.policies..")
            .layer("Service types").definedBy("org.ikigaidigital.services.dtos..", "org.ikigaidigital.services.exceptions..")
            .layer("Ports").definedBy("org.ikigaidigital.db.repositories")
            .layer("Jdbc adapters").definedBy("org.ikigaidigital.db.repositories.jdbc..")
            .layer("Mappers").definedBy("org.ikigaidigital.db.mappers..")
            .layer("Entities").definedBy("org.ikigaidigital.db.entities..")
            .layer("Config").definedBy("org.ikigaidigital.config..")
            .whereLayer("Controllers").mayNotBeAccessedByAnyLayer()
            .whereLayer("Responses").mayOnlyBeAccessedByLayers("Controllers", "Config")
            .whereLayer("Services").mayOnlyBeAccessedByLayers("Controllers", "Config")
            .whereLayer("Service types").mayOnlyBeAccessedByLayers("Controllers", "Responses", "Services", "Ports", "Jdbc adapters", "Mappers")
            .whereLayer("Ports").mayOnlyBeAccessedByLayers("Services", "Jdbc adapters", "Config")
            .whereLayer("Jdbc adapters").mayNotBeAccessedByAnyLayer()
            .whereLayer("Mappers").mayOnlyBeAccessedByLayers("Jdbc adapters")
            .whereLayer("Entities").mayOnlyBeAccessedByLayers("Controllers", "Responses", "Services", "Ports", "Jdbc adapters", "Mappers")
            .whereLayer("Config").mayNotBeAccessedByAnyLayer();
}
