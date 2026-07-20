package com.txnyz.agentops.servicerequest.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.txnyz.agentops.servicerequest.application.ServiceRequestIdempotencyRepository;
import com.txnyz.agentops.servicerequest.application.ServiceRequestQueue;
import com.txnyz.agentops.servicerequest.application.ServiceRequestRepository;
import com.txnyz.agentops.servicerequest.domain.ServiceCatalogItem;
import com.txnyz.agentops.servicerequest.domain.ServiceRequest;
import com.txnyz.agentops.servicerequest.domain.ServiceRequestStatus;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDate;
import java.util.Set;
import org.apache.ibatis.builder.xml.XMLMapperBuilder;
import org.apache.ibatis.io.Resources;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import org.testcontainers.mysql.MySQLContainer;

class ServiceRequestPersistenceIntegrationTest {

    private static final String EMPLOYEE_ID = "20000000-0000-0000-0000-000000000003";
    private static final String DEPARTMENT_ID = "00000000-0000-0000-0000-000000000001";
    private static final String CATALOG_ID = "70000000-0000-0000-0000-000000000001";
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("agentops_service_request_test")
            .withUsername("agentops")
            .withPassword("agentops_test_password");

    private static SqlSessionFactory sqlSessionFactory;

    @BeforeAll
    static void migrateAndConfigureMyBatis() throws IOException {
        MYSQL.start();
        Flyway flyway = Flyway.configure()
                .dataSource(MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword())
                .locations("classpath:db/migration")
                .cleanDisabled(true)
                .load();
        assertThat(flyway.migrate().success).isTrue();
        flyway.validate();
        sqlSessionFactory = createSqlSessionFactory();
    }

    @AfterAll
    static void stopContainer() {
        MYSQL.stop();
    }

    @Test
    void flywayCreatesCatalogWorkflowRoleAndScopedPermissions() throws SQLException {
        try (Connection connection = MYSQL.createConnection("")) {
            assertThat(rowCount(connection, "service_catalog_items")).isEqualTo(4);
            assertThat(rowCount(connection, "service_requests")).isGreaterThanOrEqualTo(4);
            assertThat(rowCount(connection, "service_request_activities")).isGreaterThanOrEqualTo(6);
            assertThat(rowCount(connection, "flyway_schema_history")).isGreaterThanOrEqualTo(8);
            assertThat(strings(connection, """
                    SELECT r.code
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN roles r ON r.id = ur.role_id
                    WHERE u.username = 'manager'
                    """)).containsExactlyInAnyOrder("EMPLOYEE", "APPROVER");
            Set<String> managerPermissions = strings(connection, """
                    SELECT p.code
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN role_permissions rp ON rp.role_id = ur.role_id
                    JOIN permissions p ON p.id = rp.permission_id
                    WHERE u.username = 'manager'
                    """);
            assertThat(managerPermissions)
                    .contains(
                            "SERVICE_REQUEST_CREATE",
                            "SERVICE_REQUEST_READ_OWN",
                            "SERVICE_REQUEST_APPROVE",
                            "TICKET_READ_OWN",
                            "TICKET_CREATE",
                            "KNOWLEDGE_READ",
                            "AGENT_USE")
                    .doesNotContain("SERVICE_REQUEST_FULFILL", "SYSTEM_ADMIN");
        }
    }

    @Test
    void queueSqlExcludesSelfApprovalAndSeparatesDepartmentFromGlobalFulfillment() {
        try (SqlSession session = sqlSessionFactory.openSession()) {
            ServiceRequestMapper mapper = session.getMapper(ServiceRequestMapper.class);
            ServiceRequestRepository.Query managerApproval = new ServiceRequestRepository.Query(
                    ServiceRequestQueue.APPROVAL, false,
                    "20000000-0000-0000-0000-000000000011", DEPARTMENT_ID,
                    null, null, 0, 20);
            assertThat(mapper.list(managerApproval))
                    .extracting(ServiceRequest::id)
                    .contains("74000000-0000-0000-0000-000000000001");

            ServiceRequestRepository.Query selfApproval = new ServiceRequestRepository.Query(
                    ServiceRequestQueue.APPROVAL, false, EMPLOYEE_ID, DEPARTMENT_ID,
                    null, null, 0, 20);
            assertThat(mapper.list(selfApproval))
                    .extracting(ServiceRequest::id)
                    .doesNotContain("74000000-0000-0000-0000-000000000001");

            ServiceRequestRepository.Query departmentFulfillment = new ServiceRequestRepository.Query(
                    ServiceRequestQueue.FULFILLMENT, false,
                    "20000000-0000-0000-0000-000000000002", DEPARTMENT_ID,
                    null, null, 0, 20);
            assertThat(mapper.list(departmentFulfillment))
                    .extracting(ServiceRequest::id)
                    .contains("74000000-0000-0000-0000-000000000002")
                    .doesNotContain("74000000-0000-0000-0000-000000000004");

            ServiceRequestRepository.Query globalFulfillment = new ServiceRequestRepository.Query(
                    ServiceRequestQueue.FULFILLMENT, true,
                    "20000000-0000-0000-0000-000000000010", DEPARTMENT_ID,
                    null, null, 0, 20);
            assertThat(mapper.list(globalFulfillment))
                    .extracting(ServiceRequest::id)
                    .contains(
                            "74000000-0000-0000-0000-000000000002",
                            "74000000-0000-0000-0000-000000000004");
        }
    }

    @Test
    void mapperPersistsDateOnlyRequestAndEnforcesOptimisticWorkflowUpdates() {
        Instant now = Instant.parse("2026-07-14T04:00:00Z");
        ServiceRequest request = new ServiceRequest(
                "71000000-0000-0000-0000-000000000001", "SR-TEST-0001", CATALOG_ID,
                "SOFTWARE_LICENSE", "软件许可证申请", "软件与账号", true,
                "40000000-0000-0000-0000-000000000004", "IDE 专业版授权",
                "业务开发需要专业版调试工具", LocalDate.parse("2026-07-20"),
                now.plusSeconds(86400), ServiceRequestStatus.PENDING_APPROVAL, "MANUAL",
                EMPLOYEE_ID, "演示员工", DEPARTMENT_ID, "总部信息技术部",
                null, null, null, null, null, null, null, null, null, null, null,
                now, now, 0);

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            ServiceRequestMapper mapper = session.getMapper(ServiceRequestMapper.class);
            ServiceCatalogItem catalog = mapper.findCatalogItem(CATALOG_ID);
            assertThat(catalog.code()).isEqualTo("SOFTWARE_LICENSE");
            assertThat(catalog.targetHours()).isEqualTo(24);
            assertThat(catalog.enabled()).isTrue();

            assertThat(mapper.insertRequest(request)).isEqualTo(1);
            session.commit();

            ServiceRequest persisted = mapper.findById(request.id());
            assertThat(persisted.neededBy()).isEqualTo(LocalDate.parse("2026-07-20"));
            assertThat(persisted.source()).isEqualTo("MANUAL");
            assertThat(persisted.requesterName()).isEqualTo("演示员工");

            ServiceRequestRepository.Query own = new ServiceRequestRepository.Query(
                    ServiceRequestQueue.MY, false, EMPLOYEE_ID, DEPARTMENT_ID,
                    null, "TEST-0001", 0, 20);
            assertThat(mapper.count(own)).isEqualTo(1);
            assertThat(mapper.list(own)).extracting(ServiceRequest::id).containsExactly(request.id());

            assertThat(mapper.decide(
                            request.id(), ServiceRequestStatus.PENDING_APPROVAL,
                            ServiceRequestStatus.APPROVED,
                            "20000000-0000-0000-0000-000000000011",
                            "预算已确认", 0, now.plusSeconds(60)))
                    .isEqualTo(1);
            assertThat(mapper.decide(
                            request.id(), ServiceRequestStatus.PENDING_APPROVAL,
                            ServiceRequestStatus.REJECTED,
                            "20000000-0000-0000-0000-000000000011",
                            "重复审批", 0, now.plusSeconds(120)))
                    .isZero();
            session.commit();

            ServiceRequest approved = mapper.findById(request.id());
            assertThat(approved.status()).isEqualTo(ServiceRequestStatus.APPROVED);
            assertThat(approved.version()).isEqualTo(1);
            assertThat(approved.decisionComment()).isEqualTo("预算已确认");
        }
    }

    @Test
    void activityTimelineAndIdempotencyRecordsAreAppendOnlyAndOperationScoped() {
        Instant now = Instant.parse("2026-07-14T04:00:00Z");
        String requestId = "71000000-0000-0000-0000-000000000002";
        ServiceRequest request = new ServiceRequest(
                requestId, "SR-TEST-0002", CATALOG_ID, "SOFTWARE_LICENSE", "软件许可证申请",
                "软件与账号", true, "40000000-0000-0000-0000-000000000004",
                "数据库工具授权", "值班排障需要", LocalDate.parse("2026-07-21"),
                now.plusSeconds(86400), ServiceRequestStatus.PENDING_APPROVAL, "AGENT_PROPOSAL",
                EMPLOYEE_ID, "演示员工", DEPARTMENT_ID, "总部信息技术部",
                null, null, null, null, null, null, null, null, null, null, null,
                now, now, 0);

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            ServiceRequestMapper mapper = session.getMapper(ServiceRequestMapper.class);
            ServiceRequestIdempotencyMapper idempotencyMapper =
                    session.getMapper(ServiceRequestIdempotencyMapper.class);
            assertThat(mapper.insertRequest(request)).isEqualTo(1);
            ServiceRequestRepository.Activity activity = new ServiceRequestRepository.Activity(
                    "72000000-0000-0000-0000-000000000001", requestId, EMPLOYEE_ID, "演示员工",
                    "CREATED", null, ServiceRequestStatus.PENDING_APPROVAL, "等待部门审批", now);
            assertThat(mapper.insertActivity(activity)).isEqualTo(1);
            assertThat(mapper.listActivities(requestId))
                    .singleElement()
                    .satisfies(saved -> {
                        assertThat(saved.actorName()).isEqualTo("演示员工");
                        assertThat(saved.body()).isEqualTo("等待部门审批");
                    });

            String recordId = "73000000-0000-0000-0000-000000000001";
            String key = "service-request-integration-0001";
            String hash = "a".repeat(64);
            assertThat(idempotencyMapper.claim(
                            recordId, EMPLOYEE_ID, key, hash,
                            Instant.parse("2030-01-01T00:00:00Z")))
                    .isEqualTo(1);
            assertThat(idempotencyMapper.claim(
                            "73000000-0000-0000-0000-000000000002", EMPLOYEE_ID,
                            key, hash, Instant.parse("2030-01-01T00:00:00Z")))
                    .isZero();
            assertThat(idempotencyMapper.complete(recordId, requestId)).isEqualTo(1);
            session.commit();

            ServiceRequestIdempotencyRepository.Record completed =
                    idempotencyMapper.find(EMPLOYEE_ID, key);
            assertThat(completed.state()).isEqualTo("COMPLETED");
            assertThat(completed.resourceId()).isEqualTo(requestId);
        }
    }

    private static SqlSessionFactory createSqlSessionFactory() throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Environment environment = new Environment("test", new JdbcTransactionFactory(), dataSource);
        MybatisConfiguration configuration = new MybatisConfiguration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        parseMapper(configuration, "mapper/servicerequest/ServiceRequestMapper.xml");
        parseMapper(configuration, "mapper/servicerequest/ServiceRequestIdempotencyMapper.xml");
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    private static void parseMapper(MybatisConfiguration configuration, String resource) throws IOException {
        try (InputStream stream = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(stream, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    private static long rowCount(Connection connection, String table) throws SQLException {
        String sql = "SELECT COUNT(*) FROM `" + table + "`";
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            result.next();
            return result.getLong(1);
        }
    }

    private static String singleString(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            assertThat(result.next()).isTrue();
            return result.getString(1);
        }
    }

    private static Set<String> strings(Connection connection, String sql) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement(sql);
                ResultSet result = statement.executeQuery()) {
            java.util.Set<String> values = new java.util.HashSet<>();
            while (result.next()) {
                values.add(result.getString(1));
            }
            return Set.copyOf(values);
        }
    }
}
