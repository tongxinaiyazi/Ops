package com.txnyz.agentops.ticket.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.txnyz.agentops.identity.application.IdentityRepository;
import com.txnyz.agentops.identity.domain.UserStatus;
import com.txnyz.agentops.ticket.application.TicketIdempotencyRepository;
import com.txnyz.agentops.ticket.application.TicketQueue;
import com.txnyz.agentops.ticket.application.TicketRepository;
import com.txnyz.agentops.ticket.domain.Ticket;
import com.txnyz.agentops.ticket.domain.TicketPriority;
import com.txnyz.agentops.ticket.domain.TicketStatus;
import java.io.IOException;
import java.io.InputStream;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.util.Map;
import java.util.Set;
import java.util.stream.Collectors;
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

class MySqlPersistenceIntegrationTest {

    private static final String EMPLOYEE_ID = "20000000-0000-0000-0000-000000000003";
    private static final String DEPARTMENT_ID = "00000000-0000-0000-0000-000000000001";
    private static final String NETWORK_CATEGORY_ID = "40000000-0000-0000-0000-000000000003";
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("agentops_test")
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
    void flywayCreatesAndSeedsTheEnterpriseSchemaInMySql84() throws SQLException {
        try (Connection connection = MYSQL.createConnection("")) {
            assertThat(tableExists(connection, "tickets")).isTrue();
            assertThat(tableExists(connection, "knowledge_index_jobs")).isTrue();
            assertThat(tableExists(connection, "agent_runs")).isTrue();
            assertThat(tableExists(connection, "audit_events")).isTrue();
            assertThat(rowCount(connection, "flyway_schema_history")).isGreaterThanOrEqualTo(7);
            assertThat(rowCount(connection, "ticket_categories")).isEqualTo(12);
            assertThat(rowCount(connection, "users")).isGreaterThanOrEqualTo(10);
        }
    }

    @Test
    void flywaySeedsLeadEngineerWithGlobalTicketAuthorityButNoAdminAuthority() throws SQLException {
        try (Connection connection = MYSQL.createConnection("")) {
            assertThat(singleString(connection, """
                    SELECT r.code
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN roles r ON r.id = ur.role_id
                    WHERE u.username = 'lead_engineer'
                    """))
                    .isEqualTo("LEAD_ENGINEER");

            Set<String> permissions = strings(connection, """
                    SELECT p.code
                    FROM users u
                    JOIN user_roles ur ON ur.user_id = u.id
                    JOIN role_permissions rp ON rp.role_id = ur.role_id
                    JOIN permissions p ON p.id = rp.permission_id
                    WHERE u.username = 'lead_engineer'
                    """);
            assertThat(permissions)
                    .contains("TICKET_MANAGE", "TICKET_MANAGE_ALL", "TICKET_READ_DEPARTMENT")
                    .doesNotContain("AUDIT_READ", "SYSTEM_ADMIN");
        }

        try (SqlSession session = sqlSessionFactory.openSession()) {
            String statement = "com.txnyz.agentops.identity.infrastructure.persistence.IdentityMapper"
                    + ".findAssignableUsers";
            java.util.List<IdentityRepository.AssignableUser> assignees = session.selectList(
                    statement,
                    Map.of("departmentId", DEPARTMENT_ID, "allDepartments", true, "limit", 100));

            assertThat(assignees)
                    .extracting(IdentityRepository.AssignableUser::id)
                    .contains("20000000-0000-0000-0000-000000000010");
        }
    }

    @Test
    void ticketMapperExecutesXmlMappingsAndEnforcesOptimisticLockPredicates() {
        Instant now = Instant.parse("2026-01-02T03:04:05.123Z");
        Ticket ticket = new Ticket(
                "50000000-0000-0000-0000-000000000001",
                "INC-TEST-000001",
                "VPN authentication failed",
                "The employee cannot authenticate to the corporate VPN.",
                NETWORK_CATEGORY_ID,
                "网络连接",
                TicketPriority.HIGH,
                TicketStatus.OPEN,
                EMPLOYEE_ID,
                "演示员工",
                DEPARTMENT_ID,
                "总部信息技术部",
                null,
                null,
                now.plusSeconds(7200),
                null,
                now,
                now,
                0);

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            TicketMapper mapper = session.getMapper(TicketMapper.class);

            assertThat(mapper.findCategory(NETWORK_CATEGORY_ID))
                    .extracting(
                            TicketRepository.Category::code,
                            TicketRepository.Category::description,
                            TicketRepository.Category::defaultPriority,
                            TicketRepository.Category::targetMinutes)
                    .containsExactly(
                            "NETWORK", "处理企业网络、VPN、Wi-Fi 与远程访问连接问题",
                            TicketPriority.HIGH, 120);
            assertThat(mapper.insertTicket(ticket, "MANUAL")).isEqualTo(1);
            session.commit();

            Ticket persisted = mapper.findById(ticket.id());
            assertThat(persisted)
                    .extracting(Ticket::ticketNo, Ticket::requesterName, Ticket::categoryName, Ticket::status)
                    .containsExactly("INC-TEST-000001", "演示员工", "网络连接", TicketStatus.OPEN);

            assertThat(mapper.updateStatus(
                            ticket.id(), TicketStatus.OPEN, TicketStatus.IN_PROGRESS, 0, now.plusSeconds(60)))
                    .isEqualTo(1);
            assertThat(mapper.updateStatus(
                            ticket.id(), TicketStatus.OPEN, TicketStatus.CANCELLED, 0, now.plusSeconds(120)))
                    .isZero();
            session.commit();

            Ticket updated = mapper.findById(ticket.id());
            assertThat(updated.status()).isEqualTo(TicketStatus.IN_PROGRESS);
            assertThat(updated.version()).isEqualTo(1);

            TicketRepository.TicketQuery ownTickets = new TicketRepository.TicketQuery(
                    TicketRepository.TicketScope.OWN,
                    EMPLOYEE_ID,
                    DEPARTMENT_ID,
                    null,
                    "INC-TEST",
                    "UPDATED_AT",
                    "DESC",
                    0,
                    20);
            assertThat(mapper.count(ownTickets)).isEqualTo(1);
            assertThat(mapper.list(ownTickets)).extracting(Ticket::id).containsExactly(ticket.id());

            TicketRepository.TicketQuery unassignedQueue = new TicketRepository.TicketQuery(
                    TicketRepository.TicketScope.DEPARTMENT,
                    EMPLOYEE_ID,
                    DEPARTMENT_ID,
                    null,
                    "INC-TEST",
                    TicketQueue.UNASSIGNED,
                    now.plusSeconds(3600),
                    "UPDATED_AT",
                    "DESC",
                    0,
                    20);
            assertThat(mapper.count(unassignedQueue)).isEqualTo(1);

            TicketRepository.DashboardCounts counts = mapper.dashboardCounts(
                    TicketRepository.TicketScope.OWN,
                    EMPLOYEE_ID,
                    DEPARTMENT_ID,
                    now,
                    now.minusSeconds(7 * 86400L));
            assertThat(counts.openTickets()).isPositive();
            assertThat(counts.unassignedTickets()).isPositive();
        }
    }

    @Test
    void idempotencyMapperAllowsOnlyOneClaimAndCompletesOnlyOnce() {
        String recordId = "60000000-0000-0000-0000-000000000001";
        String key = "integration-create-ticket-0001";
        String requestHash = "a".repeat(64);

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            TicketIdempotencyMapper mapper = session.getMapper(TicketIdempotencyMapper.class);

            assertThat(mapper.claim(
                            recordId,
                            EMPLOYEE_ID,
                            key,
                            requestHash,
                            Instant.parse("2030-01-01T00:00:00Z")))
                    .isEqualTo(1);
            assertThat(mapper.claim(
                            "60000000-0000-0000-0000-000000000002",
                            EMPLOYEE_ID,
                            key,
                            requestHash,
                            Instant.parse("2030-01-01T00:00:00Z")))
                    .isZero();

            TicketIdempotencyRepository.Record claimed = mapper.find(EMPLOYEE_ID, key);
            assertThat(claimed.requestHash()).isEqualTo(requestHash);
            assertThat(claimed.state()).isEqualTo("PROCESSING");

            assertThat(mapper.complete(recordId, "50000000-0000-0000-0000-000000000099"))
                    .isEqualTo(1);
            assertThat(mapper.complete(recordId, "50000000-0000-0000-0000-000000000099"))
                    .isZero();
            session.commit();

            TicketIdempotencyRepository.Record completed = mapper.find(EMPLOYEE_ID, key);
            assertThat(completed.state()).isEqualTo("COMPLETED");
            assertThat(completed.resourceId()).isEqualTo("50000000-0000-0000-0000-000000000099");
        }
    }

    @Test
    void identityDirectoryMapperFiltersUsersByKeywordStatusAndRole() {
        IdentityRepository.DirectoryQuery query = new IdentityRepository.DirectoryQuery(
                "平台管理员", UserStatus.ACTIVE, "ADMIN", 0, 20);

        try (SqlSession session = sqlSessionFactory.openSession()) {
            String namespace = "com.txnyz.agentops.identity.infrastructure.persistence.IdentityMapper";
            Map<String, Object> parameters = Map.of("q", query);
            java.util.List<?> rows = session.selectList(namespace + ".listDirectory", parameters);
            Long total = session.selectOne(namespace + ".countDirectory", parameters);

            assertThat(rows).hasSize(1);
            assertThat(rows.getFirst().toString()).contains("username=admin", "rolesCsv=ADMIN");
            assertThat(total).isEqualTo(1L);
        }
    }

    private static SqlSessionFactory createSqlSessionFactory() throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Environment environment = new Environment("test", new JdbcTransactionFactory(), dataSource);
        MybatisConfiguration configuration = new MybatisConfiguration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        parseMapper(configuration, "mapper/ticket/TicketMapper.xml");
        parseMapper(configuration, "mapper/ticket/TicketIdempotencyMapper.xml");
        parseMapper(configuration, "mapper/identity/IdentityMapper.xml");
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }

    private static void parseMapper(MybatisConfiguration configuration, String resource) throws IOException {
        try (InputStream stream = Resources.getResourceAsStream(resource)) {
            new XMLMapperBuilder(stream, configuration, resource, configuration.getSqlFragments()).parse();
        }
    }

    private static boolean tableExists(Connection connection, String table) throws SQLException {
        String sql = "SELECT COUNT(*) FROM information_schema.tables "
                + "WHERE table_schema = DATABASE() AND table_name = ?";
        try (PreparedStatement statement = connection.prepareStatement(sql)) {
            statement.setString(1, table);
            try (ResultSet result = statement.executeQuery()) {
                result.next();
                return result.getInt(1) == 1;
            }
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
            java.util.List<String> values = new java.util.ArrayList<>();
            while (result.next()) {
                values.add(result.getString(1));
            }
            return values.stream().collect(Collectors.toUnmodifiableSet());
        }
    }
}
