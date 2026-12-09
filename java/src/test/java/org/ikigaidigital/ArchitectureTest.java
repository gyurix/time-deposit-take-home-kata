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
    static final ArchRule entitiesDependOnNothingElse = classes().that().resideInAPackage("org.ikigaidigital.entities..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("org.ikigaidigital.entities..", "java..", "lombok..");

    @ArchTest
    static final ArchRule servicesDependOnlyOnTheEntities = classes().that().resideInAPackage("org.ikigaidigital.services..")
            .should().onlyDependOnClassesThat().resideInAnyPackage("org.ikigaidigital.services..",
                    "org.ikigaidigital.entities..", "java..", "org.slf4j..", "lombok..");

    @ArchTest
    static final ArchRule layersAreUsedOnlyFromAbove = layeredArchitecture().consideringOnlyDependenciesInLayers()
            .layer("Controllers").definedBy("org.ikigaidigital.controllers..")
            .layer("Responses").definedBy("org.ikigaidigital.responses..")
            .layer("Services").definedBy("org.ikigaidigital.services..")
            .layer("Repositories").definedBy("org.ikigaidigital.repositories..")
            .layer("Entities").definedBy("org.ikigaidigital.entities..")
            .layer("Config").definedBy("org.ikigaidigital.config..")
            .whereLayer("Controllers").mayNotBeAccessedByAnyLayer()
            .whereLayer("Responses").mayOnlyBeAccessedByLayers("Controllers", "Config")
            .whereLayer("Services").mayOnlyBeAccessedByLayers("Controllers", "Responses", "Repositories", "Config")
            .whereLayer("Repositories").mayNotBeAccessedByAnyLayer()
            .whereLayer("Entities").mayOnlyBeAccessedByLayers("Controllers", "Responses", "Services", "Repositories")
            .whereLayer("Config").mayNotBeAccessedByAnyLayer();
}
