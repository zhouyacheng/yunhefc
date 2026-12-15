package com.yunhefc;

import com.tngtech.archunit.base.DescribedPredicate;
import com.tngtech.archunit.core.domain.JavaClass;
import com.tngtech.archunit.core.domain.JavaClasses;
import com.tngtech.archunit.core.importer.ImportOption;
import com.tngtech.archunit.junit.AnalyzeClasses;
import com.tngtech.archunit.junit.ArchTest;
import com.tngtech.archunit.lang.ArchRule;

import java.util.Arrays;

import static com.tngtech.archunit.lang.syntax.ArchRuleDefinition.noClasses;

@AnalyzeClasses(packages = "com.yunhefc", importOptions = ImportOption.DoNotIncludeTests.class)

class ArchitectureTest {

    private static final String[] BUSINESS_DOMAINS = {
            "auth", "player", "match", "registration", "attendance", "event", "lineup",
            "grouping", "notification", "audit", "settings", "query", "stats",
            "activity", "ledger", "content", "vote", "sponsor", "fixedgroup", "message"
    };

    private static final DescribedPredicate<JavaClass> OTHER_BUSINESS_DOMAIN_EXCEPT_AUDIT_APPLICATION =
            DescribedPredicate.describe("其他业务域（audit.application 除外）", target -> {
                String pkg = target.getPackageName();
                for (String domain : BUSINESS_DOMAINS) {
                    if (!inDomainPackage(pkg, domain)) {
                        continue;
                    }
                    if ("stats".equals(domain)) {
                        return false;
                    }
                    boolean auditApplication = pkg.equals("com.yunhefc.audit.application")
                            || pkg.startsWith("com.yunhefc.audit.application.");
                    return !("audit".equals(domain) && auditApplication);
                }
                return false;
            });

    @ArchTest
    static final ArchRule controllersMustNotAccessMappers =
            noClasses().that().resideInAPackage("..controller..")
                    .should().dependOnClassesThat().haveSimpleNameEndingWith("Mapper")
                    .because("controller 只能调用 application 服务");

    @ArchTest
    static final ArchRule commonAndContractsMustNotDependOnBusinessDomains =
            noClasses().that().resideInAnyPackage("com.yunhefc.common..", "com.yunhefc.contracts..")
                    .should().dependOnClassesThat().resideInAnyPackage(domainPackages())
                    .because("common/contracts 是横切基础包，不能反向依赖业务域");

    @ArchTest
    static final ArchRule infraMustNotDependOnBusinessDomains =
            noClasses().that().resideInAPackage("com.yunhefc.infra..")
                    .should().dependOnClassesThat().resideInAnyPackage(domainPackages())
                    .because("infra 是共享技术适配层，业务事件经 contracts 端口接入");

    @ArchTest
    static final ArchRule domainLayerMustNotDependOnInfrastructure =
            noClasses().that().resideInAPackage("com.yunhefc..domain..")
                    .should().dependOnClassesThat().resideInAPackage("com.yunhefc.infra..")
                    .because("依赖方向 controller → application → domain；领域层不得反向依赖 infra 实现");

    @ArchTest
    static void domainsMustNotAccessOtherDomainInfrastructure(JavaClasses classes) {
        for (String domain : BUSINESS_DOMAINS) {
            noClasses().that().resideInAPackage("com.yunhefc." + domain + "..")
                    .should().dependOnClassesThat().resideInAnyPackage(otherDomainInfrastructure(domain))
                    .because(domain + " 只能通过 contracts port 或对方 application 服务跨域读取")
                    .check(classes);
        }
    }

    @ArchTest
    static final ArchRule statsMustOnlyDependOnContractsOrAuditApplication =
            noClasses().that().resideInAPackage("com.yunhefc.stats..")
                    .should().dependOnClassesThat(OTHER_BUSINESS_DOMAIN_EXCEPT_AUDIT_APPLICATION)
                    .because("stats 汇总与查询经 contracts 只读端口依赖其他业务域；"
                            + "历史排行榜导入管理仅写自有表并经 audit.application 写审计");

    @ArchTest
    static final ArchRule eventMustOnlyReadGroupingThroughContracts =
            noClasses().that().resideInAPackage("com.yunhefc.event..")
                    .should().dependOnClassesThat().resideInAPackage("com.yunhefc.grouping..")
                    .because("event 只经 contracts.grouping 只读 port 读取已保存分组，"
                            + "不依赖 grouping application/domain/表");

    @ArchTest
    static final ArchRule onlyQueryMayDependOnStats =
            noClasses().that().resideInAnyPackage(domainPackagesExcept("stats", "query"))
                    .should().dependOnClassesThat().resideInAPackage("com.yunhefc.stats..")
                    .because("仅 query 可依赖 stats 接口");

    private static boolean inDomainPackage(String pkg, String domain) {
        String prefix = "com.yunhefc." + domain;
        return pkg.equals(prefix) || pkg.startsWith(prefix + ".");
    }

    private static String[] domainPackages() {
        return Arrays.stream(BUSINESS_DOMAINS)
                .map(domain -> "com.yunhefc." + domain + "..")
                .toArray(String[]::new);
    }

    private static String[] domainPackagesExcept(String... excluded) {
        return Arrays.stream(BUSINESS_DOMAINS)
                .filter(domain -> Arrays.stream(excluded).noneMatch(domain::equals))
                .map(domain -> "com.yunhefc." + domain + "..")
                .toArray(String[]::new);
    }

    private static String[] otherDomainInfrastructure(String domain) {
        return Arrays.stream(BUSINESS_DOMAINS)
                .filter(other -> !other.equals(domain))
                .map(other -> "com.yunhefc." + other + ".infrastructure..")
                .toArray(String[]::new);
    }
}
