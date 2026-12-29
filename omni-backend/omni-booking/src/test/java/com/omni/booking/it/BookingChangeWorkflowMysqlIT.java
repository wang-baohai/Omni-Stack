package com.omni.booking.it;

import com.baomidou.mybatisplus.annotation.DbType;
import com.baomidou.mybatisplus.core.MybatisConfiguration;
import com.baomidou.mybatisplus.core.MybatisSqlSessionFactoryBuilder;
import com.baomidou.mybatisplus.extension.plugins.MybatisPlusInterceptor;
import com.baomidou.mybatisplus.extension.plugins.handler.TenantLineHandler;
import com.baomidou.mybatisplus.extension.plugins.inner.OptimisticLockerInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.PaginationInnerInterceptor;
import com.baomidou.mybatisplus.extension.plugins.inner.TenantLineInnerInterceptor;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.omni.booking.client.InternalServiceContracts;
import com.omni.booking.client.WorkflowInternalClient;
import com.omni.booking.consumer.WorkflowCompletionConsumer;
import com.omni.booking.dto.BookingChangeDtos;
import com.omni.booking.entity.BkgChangeDetail;
import com.omni.booking.entity.BkgChangeRequest;
import com.omni.booking.entity.BkgReservation;
import com.omni.booking.entity.BkgSegment;
import com.omni.booking.mapper.BkgChangeDetailMapper;
import com.omni.booking.mapper.BkgChangeRequestMapper;
import com.omni.booking.mapper.BkgEventInboxMapper;
import com.omni.booking.mapper.BkgReservationMapper;
import com.omni.booking.mapper.BkgSegmentMapper;
import com.omni.booking.security.BookingTenantTablePolicy;
import com.omni.booking.service.BookingApproveService;
import com.omni.booking.service.BookingConfigFlagService;
import com.omni.booking.service.PresetSpSwitchService;
import com.omni.booking.service.impl.BookingChangeFailureRecorder;
import com.omni.booking.service.impl.BookingChangeServiceImpl;
import com.omni.booking.service.impl.BookingChangeTxRunner;
import com.omni.booking.service.impl.BookingWorkflowCoordinator;
import com.omni.common.core.result.BusinessException;
import com.omni.common.core.result.R;
import com.omni.common.service.identity.ServiceIdentityContext;
import com.omni.common.service.identity.ServiceRequestIdentity;
import net.sf.jsqlparser.expression.Expression;
import net.sf.jsqlparser.expression.LongValue;
import org.apache.ibatis.datasource.unpooled.UnpooledDataSource;
import org.apache.ibatis.mapping.Environment;
import org.apache.ibatis.session.SqlSession;
import org.apache.ibatis.session.SqlSessionFactory;
import org.apache.ibatis.transaction.jdbc.JdbcTransactionFactory;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;
import org.mockito.Mockito;

import java.math.BigDecimal;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.Statement;
import java.time.LocalDate;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.when;

/**
 * WP-07 真实 MySQL 8.4 集成测试：
 * 1) FLIGHT_EDIT 混合拆分落库（直连 AGREED + 审批 APPROVING）；
 * 2) 在审互斥拦截 409；
 * 3) 工作流审批通过回调执行失败 → 业务表修改回滚但 REQUIRES_NEW 独立事务保留 execute_remark；
 * 4) 故障修复后同 eventId 二次回调成功生效并写入 bkg_event_inbox，第三次重放幂等忽略。
 */
@EnabledIfSystemProperty(named = "cargo.it.mysql.enabled", matches = "true")
class BookingChangeWorkflowMysqlIT {

    private static String jdbcUrl;
    private static String username;
    private static String password;
    private static SqlSessionFactory sqlSessionFactory;

    @BeforeAll
    static void setUp() {
        jdbcUrl = System.getProperty("cargo.it.mysql.url");
        username = System.getProperty("cargo.it.mysql.username", "root");
        password = System.getProperty("cargo.it.mysql.password", "root123");

        UnpooledDataSource ds = new UnpooledDataSource("com.mysql.cj.jdbc.Driver", jdbcUrl, username, password);
        BookingTenantTablePolicy tenantPolicy = new BookingTenantTablePolicy();

        MybatisPlusInterceptor interceptor = new MybatisPlusInterceptor();
        interceptor.addInnerInterceptor(new TenantLineInnerInterceptor(new TenantLineHandler() {
            @Override public Expression getTenantId() { return new LongValue(ServiceIdentityContext.requireTenantId()); }
            @Override public boolean ignoreTable(String tableName) { return !tenantPolicy.appliesTo(tableName); }
        }));
        interceptor.addInnerInterceptor(new OptimisticLockerInnerInterceptor());
        interceptor.addInnerInterceptor(new PaginationInnerInterceptor(DbType.MYSQL));

        MybatisConfiguration config = new MybatisConfiguration();
        config.setMapUnderscoreToCamelCase(true);
        config.addInterceptor(interceptor);
        config.addMapper(BkgReservationMapper.class);
        config.addMapper(BkgSegmentMapper.class);
        config.addMapper(BkgChangeRequestMapper.class);
        config.addMapper(BkgChangeDetailMapper.class);
        config.addMapper(BkgEventInboxMapper.class);
        config.setEnvironment(new Environment("booking-wp07-mysql-it", new JdbcTransactionFactory(), ds));
        sqlSessionFactory = new MybatisSqlSessionFactoryBuilder().build(config);
    }

    @AfterEach
    void tearDown() {
        ServiceIdentityContext.clear();
    }

    @Test
    void mixedFlightEditInFlightConflictAndRequiresNewFailureRollbackShouldWorkOnMysql() throws Exception {
        ServiceIdentityContext.set(new ServiceRequestIdentity(1L, 1L, "admin"));
        try (Connection conn = DriverManager.getConnection(jdbcUrl, username, password)) {
            cleanup(conn);
        }

        ObjectMapper mapper = new ObjectMapper().findAndRegisterModules();
        BookingConfigFlagService flagService = Mockito.mock(BookingConfigFlagService.class);
        when(flagService.isEnabled(any())).thenReturn(false);

        WorkflowInternalClient wfClient = Mockito.mock(WorkflowInternalClient.class);
        InternalServiceContracts.WorkflowModelVersionDTO mv = new InternalServiceContracts.WorkflowModelVersionDTO();
        mv.setId(501L);
        when(wfClient.getCurrentPublishedModelVersion(1L, "BOOKING_CHANGE")).thenReturn(R.ok(mv));
        InternalServiceContracts.WorkflowStartResponse started = new InternalServiceContracts.WorkflowStartResponse();
        started.setProcessInstanceId("PI-WP07-MYSQL-1");
        when(wfClient.start(eq(1L), any())).thenReturn(R.ok(started));

        // 1. 准备基础已确认订舱与航段
        Long resId;
        Long segId;
        try (SqlSession s = sqlSessionFactory.openSession(true)) {
            BkgReservation res = new BkgReservation();
            res.setTenantId(1L);
            res.setReservationNo("RES-WP07-001");
            res.setAwbPrefix("112");
            res.setAwbNo("10000012");
            res.setAwbType("N");
            res.setDi("I");
            res.setOrigin("PVG");
            res.setDest("LAX");
            res.setOwnParticipantCode("AGT001");
            res.setSalesPolicyCode("SP-GEN");
            res.setPieces(10);
            res.setWeight(new BigDecimal("100.000"));
            res.setChargeWeight(new BigDecimal("100.000"));
            res.setVolume(new BigDecimal("0.600"));
            res.setCargoDesc("CONSOL CARGO");
            res.setRemarks("ORIG_REMARK");
            res.setOwnerUserId(1L);
            s.getMapper(BkgReservationMapper.class).insert(res);
            resId = res.getId();

            BkgSegment seg = new BkgSegment();
            seg.setTenantId(1L);
            seg.setResId(resId);
            seg.setCarrierCode("MU");
            seg.setFlightNo("587");
            seg.setFlightDate(LocalDate.of(2026, 9, 10));
            seg.setDepAirportCode("PVG");
            seg.setArrAirportCode("LAX");
            seg.setSalesPolicyCode("SP-GEN");
            seg.setStatus("SS");
            seg.setReqPieces(10);
            seg.setCfmPieces(10);
            seg.setReqWeight(new BigDecimal("100.000"));
            seg.setReqChargeWeight(new BigDecimal("100.000"));
            seg.setReqVolume(new BigDecimal("0.600"));
            seg.setCfmWeight(new BigDecimal("100.000"));
            seg.setCfmChargeWeight(new BigDecimal("100.000"));
            seg.setCfmVolume(new BigDecimal("0.600"));
            seg.setSegRemarks("ORIG_SEG_REMARK");
            s.getMapper(BkgSegmentMapper.class).insert(seg);
            segId = seg.getId();
        }

        // 2. 提交混合 FLIGHT_EDIT（改件数 + 改订舱备注 + 改航段备注）
        Long approvalChangeId;
        try (SqlSession s = sqlSessionFactory.openSession(true)) {
            BookingApproveService approveService = Mockito.mock(BookingApproveService.class);
            BookingWorkflowCoordinator coordinator =
                    new BookingWorkflowCoordinator(wfClient, s.getMapper(BkgChangeRequestMapper.class));
            BookingChangeFailureRecorder failureRecorder =
                    new BookingChangeFailureRecorder(s.getMapper(BkgChangeRequestMapper.class));
            BookingChangeServiceImpl changeService = new BookingChangeServiceImpl(
                    s.getMapper(BkgReservationMapper.class), s.getMapper(BkgSegmentMapper.class),
                    s.getMapper(BkgChangeRequestMapper.class), s.getMapper(BkgChangeDetailMapper.class),
                    flagService, approveService, coordinator, failureRecorder, new BookingChangeTxRunner(), mapper);

            BookingChangeDtos.SubmitChangeRequest req = new BookingChangeDtos.SubmitChangeRequest();
            req.setResId(resId);
            req.setSegmentIds(List.of(segId));
            req.setChangeType(BookingChangeDtos.TYPE_FLIGHT_EDIT);
            req.setNewPieces(18);
            req.setNewRemarks("UPDATED_REMARK");
            req.setNewSegRemarks("UPDATED_SEG_REMARK");

            BookingChangeDtos.SubmitChangeResponse resp = changeService.submitChange(req);
            assertThat(resp.directAgreedChange()).isNotNull();
            assertThat(resp.directAgreedChange().status()).isEqualTo("AGREED");
            assertThat(resp.approvalChange()).isNotNull();
            assertThat(resp.approvalChange().status()).isEqualTo("APPROVING");
            assertThat(resp.approvalChange().workflowStartStatus()).isEqualTo("STARTED");
            approvalChangeId = resp.approvalChange().id();

            // 3. 在审互斥验证：同一航段再次提交 FLIGHT_EDIT 备注应抛 409
            BookingChangeDtos.SubmitChangeRequest dup = new BookingChangeDtos.SubmitChangeRequest();
            dup.setResId(resId);
            dup.setSegmentIds(List.of(segId));
            dup.setChangeType(BookingChangeDtos.TYPE_FLIGHT_EDIT);
            dup.setNewSegRemarks("ANOTHER_SEG_REMARK");
            assertThatThrownBy(() -> changeService.submitChange(dup))
                    .isInstanceOf(BusinessException.class)
                    .extracting(e -> ((BusinessException) e).getCode())
                    .isEqualTo(409);
        }

        // 验证件数已直接生效，但备注尚未改
        try (SqlSession s = sqlSessionFactory.openSession(true)) {
            BkgReservation r = s.getMapper(BkgReservationMapper.class).selectById(resId);
            assertThat(r.getPieces()).isEqualTo(18);
            assertThat(r.getRemarks()).isEqualTo("ORIG_REMARK");
        }

        // 4. 模拟工作流审批通过回调执行失败：外层事务回滚（remarks 保持 ORIG_REMARK），但独立连接(REQUIRES_NEW)落库 execute_remark
        AtomicBoolean failSaveRemarks = new AtomicBoolean(true);
        InternalServiceContracts.WorkflowCompletedEvent event = new InternalServiceContracts.WorkflowCompletedEvent();
        event.setEventId("wf-wp07-evt-001");
        event.setEventType(WorkflowCompletionConsumer.EVENT_WORKFLOW_COMPLETED);
        event.setTenantId(1L);
        event.setBusinessType("BOOKING_CHANGE");
        event.setBusinessKey(approvalChangeId + ":1");
        event.setResult("APPROVED");

        // 模拟 REQUIRES_NEW 独立事务记录器
        BookingChangeFailureRecorder independentRecorder = new BookingChangeFailureRecorder(null) {
            @Override
            public void recordFailure(Long changeId, String reason) {
                try (SqlSession reqNewSession = sqlSessionFactory.openSession(true)) {
                    new BookingChangeFailureRecorder(reqNewSession.getMapper(BkgChangeRequestMapper.class))
                            .recordFailure(changeId, reason);
                }
            }
        };

        // 首次回调：手动控制 JDBC 事务（autoCommit=false）以验证真实 MySQL 回滚 + 独立连接保留失败备注
        try (SqlSession txSession = sqlSessionFactory.openSession(false)) {
            BookingApproveService approveService = Mockito.mock(BookingApproveService.class);
            doAnswer(inv -> {
                if (failSaveRemarks.get()) {
                    throw new BusinessException(400, "模拟批舱备注校验失败");
                }
                BkgSegment seg = txSession.getMapper(BkgSegmentMapper.class).selectById(segId);
                seg.setSegRemarks("UPDATED_SEG_REMARK");
                txSession.getMapper(BkgSegmentMapper.class).updateById(seg);
                return null;
            }).when(approveService).saveSegmentsRemarks(any(), any());

            BookingChangeServiceImpl cbService = new BookingChangeServiceImpl(
                    txSession.getMapper(BkgReservationMapper.class), txSession.getMapper(BkgSegmentMapper.class),
                    txSession.getMapper(BkgChangeRequestMapper.class), txSession.getMapper(BkgChangeDetailMapper.class),
                    flagService, approveService, Mockito.mock(BookingWorkflowCoordinator.class),
                    independentRecorder, new BookingChangeTxRunner(), mapper);
            WorkflowCompletionConsumer consumer = new WorkflowCompletionConsumer(
                    txSession.getMapper(BkgEventInboxMapper.class), cbService,
                    Mockito.mock(PresetSpSwitchService.class), mapper);

            assertThatThrownBy(() -> consumer.processEvent(event))
                    .isInstanceOf(BusinessException.class)
                    .hasMessageContaining("模拟批舱备注校验失败");
            txSession.rollback();
        }

        // 核对 MySQL：订舱主表备注回滚为 ORIG_REMARK，变更单停留在 APPROVING 且 execute_remark 已持久化
        try (SqlSession s = sqlSessionFactory.openSession(true)) {
            BkgReservation r = s.getMapper(BkgReservationMapper.class).selectById(resId);
            BkgChangeRequest c = s.getMapper(BkgChangeRequestMapper.class).selectById(approvalChangeId);
            assertThat(r.getRemarks()).isEqualTo("ORIG_REMARK");
            assertThat(c.getStatus()).isEqualTo("APPROVING");
            assertThat(c.getExecuteSuccess()).isEqualTo(0);
            assertThat(c.getExecuteRemark()).contains("模拟批舱备注校验失败");
        }

        // 5. 修复故障后重放同一个 eventId：第二次成功生效并写入 Inbox，第三次幂等忽略
        failSaveRemarks.set(false);
        try (SqlSession txSession = sqlSessionFactory.openSession(true)) {
            BookingApproveService approveService = Mockito.mock(BookingApproveService.class);
            doAnswer(inv -> {
                BkgSegment seg = txSession.getMapper(BkgSegmentMapper.class).selectById(segId);
                seg.setSegRemarks("UPDATED_SEG_REMARK");
                txSession.getMapper(BkgSegmentMapper.class).updateById(seg);
                return null;
            }).when(approveService).saveSegmentsRemarks(any(), any());

            BookingChangeServiceImpl cbService = new BookingChangeServiceImpl(
                    txSession.getMapper(BkgReservationMapper.class), txSession.getMapper(BkgSegmentMapper.class),
                    txSession.getMapper(BkgChangeRequestMapper.class), txSession.getMapper(BkgChangeDetailMapper.class),
                    flagService, approveService, Mockito.mock(BookingWorkflowCoordinator.class),
                    independentRecorder, new BookingChangeTxRunner(), mapper);
            WorkflowCompletionConsumer consumer = new WorkflowCompletionConsumer(
                    txSession.getMapper(BkgEventInboxMapper.class), cbService,
                    Mockito.mock(PresetSpSwitchService.class), mapper);

            assertThat(consumer.processEvent(event)).isTrue();
            // 第三次重放应被收件箱幂等跳过
            assertThat(consumer.processEvent(event)).isFalse();

            BkgReservation r = txSession.getMapper(BkgReservationMapper.class).selectById(resId);
            BkgSegment seg = txSession.getMapper(BkgSegmentMapper.class).selectById(segId);
            BkgChangeRequest c = txSession.getMapper(BkgChangeRequestMapper.class).selectById(approvalChangeId);
            assertThat(r.getRemarks()).isEqualTo("UPDATED_REMARK");
            assertThat(seg.getSegRemarks()).isEqualTo("UPDATED_SEG_REMARK");
            assertThat(c.getStatus()).isEqualTo("AGREED");
            assertThat(c.getExecuteSuccess()).isEqualTo(1);
        }
    }

    private void cleanup(Connection conn) throws Exception {
        try (Statement st = conn.createStatement()) {
            st.executeUpdate("DELETE FROM bkg_event_inbox");
            st.executeUpdate("DELETE FROM bkg_change_detail");
            st.executeUpdate("DELETE FROM bkg_change_request");
            st.executeUpdate("DELETE FROM bkg_segment");
            st.executeUpdate("DELETE FROM bkg_reservation");
        }
    }
}
