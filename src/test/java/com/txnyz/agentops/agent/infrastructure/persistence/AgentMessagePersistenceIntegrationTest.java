package com.txnyz.agentops.agent.infrastructure.persistence;

import static org.assertj.core.api.Assertions.assertThat;

import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.txnyz.agentops.agent.application.AgentRepository;
import com.txnyz.agentops.agent.domain.AgentRunState;
import java.io.IOException;
import java.io.InputStream;
import java.time.Instant;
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

class AgentMessagePersistenceIntegrationTest {

    private static final String EMPLOYEE_ID = "20000000-0000-0000-0000-000000000003";
    private static final String DEPARTMENT_ID = "00000000-0000-0000-0000-000000000001";
    private static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4")
            .withDatabaseName("agentops_agent_test")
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
    void messageMapperPagesNewestFirstWithoutChangingTheExistingRecentMessageQuery() {
        Instant now = Instant.parse("2026-07-12T01:00:00Z");
        AgentRepository.Conversation conversation = new AgentRepository.Conversation(
                "71000000-0000-0000-0000-000000000001", EMPLOYEE_ID, DEPARTMENT_ID,
                "VPN 会话", "ACTIVE", now, now, 0, null);
        AgentRepository.AgentRun run = new AgentRepository.AgentRun(
                "72000000-0000-0000-0000-000000000001", conversation.id(), EMPLOYEE_ID,
                AgentRunState.COMPLETED, "fake-chat", "agent-system-v2", "service-desk-tools-v2",
                0, 10, 5, null, now, now.plusSeconds(3), 0, now);
        AgentRepository.Message first = message(
                "73000000-0000-0000-0000-000000000001", conversation.id(), run.id(),
                "USER", "如何重置 VPN？", null, now);
        AgentRepository.Message second = message(
                "73000000-0000-0000-0000-000000000002", conversation.id(), run.id(),
                "ASSISTANT", "请重新签发证书。", "[]", now.plusSeconds(1));
        AgentRepository.Message third = message(
                "73000000-0000-0000-0000-000000000003", conversation.id(), run.id(),
                "USER", "证书入口在哪里？", null, now.plusSeconds(2));

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            AgentMapper mapper = session.getMapper(AgentMapper.class);
            assertThat(mapper.insertConversation(conversation)).isEqualTo(1);
            assertThat(mapper.insertRun(run)).isEqualTo(1);
            assertThat(mapper.insertMessage(first)).isEqualTo(1);
            assertThat(mapper.insertMessage(second)).isEqualTo(1);
            assertThat(mapper.insertMessage(third)).isEqualTo(1);
            session.commit();

            assertThat(mapper.countMessages(conversation.id())).isEqualTo(3);
            assertThat(mapper.listMessagePage(conversation.id(), 1, 1))
                    .extracting(AgentRepository.Message::id)
                    .containsExactly(second.id());
            assertThat(mapper.listMessages(conversation.id(), 2))
                    .extracting(AgentRepository.Message::id)
                    .containsExactly(third.id(), second.id());
        }
    }

    @Test
    void messageMapperUsesIdAsStableTieBreakerWhenTimestampsMatch() {
        Instant now = Instant.parse("2026-07-12T02:00:00Z");
        AgentRepository.Conversation conversation = new AgentRepository.Conversation(
                "71000000-0000-0000-0000-000000000101", EMPLOYEE_ID, DEPARTMENT_ID,
                "同毫秒消息会话", "ACTIVE", now, now, 0, null);
        AgentRepository.AgentRun run = new AgentRepository.AgentRun(
                "72000000-0000-0000-0000-000000000101", conversation.id(), EMPLOYEE_ID,
                AgentRunState.COMPLETED, "fake-chat", "agent-system-v2", "service-desk-tools-v2",
                0, 10, 5, null, now, now.plusSeconds(3), 0, now);
        AgentRepository.Message lowerId = message(
                "73000000-0000-0000-0000-000000000101", conversation.id(), run.id(),
                "USER", "第一条同毫秒消息", null, now);
        AgentRepository.Message higherId = message(
                "73000000-0000-0000-0000-000000000102", conversation.id(), run.id(),
                "ASSISTANT", "第二条同毫秒消息", "[]", now);

        try (SqlSession session = sqlSessionFactory.openSession(false)) {
            AgentMapper mapper = session.getMapper(AgentMapper.class);
            assertThat(mapper.insertConversation(conversation)).isEqualTo(1);
            assertThat(mapper.insertRun(run)).isEqualTo(1);
            assertThat(mapper.insertMessage(lowerId)).isEqualTo(1);
            assertThat(mapper.insertMessage(higherId)).isEqualTo(1);
            session.commit();

            assertThat(mapper.listMessagePage(conversation.id(), 0, 10))
                    .extracting(AgentRepository.Message::id)
                    .containsExactly(higherId.id(), lowerId.id());
        }
    }

    private static AgentRepository.Message message(
            String id,
            String conversationId,
            String runId,
            String role,
            String content,
            String citationsJson,
            Instant createdAt) {
        return new AgentRepository.Message(
                id, conversationId, runId, role, content, citationsJson, createdAt);
    }

    private static SqlSessionFactory createSqlSessionFactory() throws IOException {
        DriverManagerDataSource dataSource = new DriverManagerDataSource(
                MYSQL.getJdbcUrl(), MYSQL.getUsername(), MYSQL.getPassword());
        Environment environment = new Environment("test", new JdbcTransactionFactory(), dataSource);
        MybatisConfiguration configuration = new MybatisConfiguration(environment);
        configuration.setMapUnderscoreToCamelCase(true);
        try (InputStream stream = Resources.getResourceAsStream("mapper/agent/AgentMapper.xml")) {
            new XMLMapperBuilder(
                    stream, configuration, "mapper/agent/AgentMapper.xml", configuration.getSqlFragments())
                    .parse();
        }
        return new MybatisSqlSessionFactoryBuilder().build(configuration);
    }
}
