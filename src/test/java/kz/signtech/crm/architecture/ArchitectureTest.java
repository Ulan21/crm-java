package kz.signtech.crm.architecture;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.fields;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.methods;
import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;
import jakarta.persistence.Entity;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.data.repository.Repository;
import org.springframework.web.bind.annotation.RestController;

/** Архитектурные правила проверяются тестом, а не договорённостью на код-ревью. */
@AnalyzeClasses(packages = "kz.signtech.crm", importOptions = ImportOption.DoNotIncludeTests.class)
class ArchitectureTest {

    @ArchTest
    static final ArchRule controllersDoNotTouchRepositories = noClasses()
            .that().areAnnotatedWith(RestController.class)
            .should().dependOnClassesThat().areAssignableTo(Repository.class)
            .because("контроллер работает через сервис: там транзакции и проверки доступа");

    @ArchTest
    static final ArchRule controllersDoNotReturnEntities = methods()
            .that().areDeclaredInClassesThat().areAnnotatedWith(RestController.class)
            .and().arePublic()
            .should().notHaveRawReturnType(com.tngtech.archunit.base.DescribedPredicate.describe(
                    "JPA-сущность", c -> c.isAnnotatedWith(Entity.class)))
            .because("наружу отдаём DTO, иначе ленивые связи и внутренние поля утекают в API");

    @ArchTest
    static final ArchRule clientsDoNotDependOnOrders = noClasses()
            .that().resideInAPackage("..client..")
            .should().dependOnClassesThat().resideInAnyPackage("..order..", "..lead..")
            .because("клиенты — нижний уровень; статистика заказов приходит через интерфейс ClientStats");

    @ArchTest
    static final ArchRule domainDoesNotKnowAboutKafka = noClasses()
            .that().resideInAnyPackage("..order..", "..lead..", "..client..", "..manager..")
            .should().dependOnClassesThat().resideInAnyPackage("org.apache.kafka..", "org.springframework.kafka..")
            .because("бизнес-модули публикуют доменные события, а доставку в Kafka делает outbox");

    @ArchTest
    static final ArchRule noFieldInjection = fields()
            .should().notBeAnnotatedWith(Autowired.class)
            .because("зависимости — через конструктор: их видно, и класс легко тестировать");
}
