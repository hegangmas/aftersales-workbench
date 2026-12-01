package com.csg.workbench.callbridge;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Delete;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Options;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface CallBridgeMapper {
    @Update("UPDATE work_phone_device SET online = 0, state = '离线', updated_at = CURRENT_TIMESTAMP(6)")
    int markAllOffline();

    @Delete("DELETE FROM work_phone_live_call")
    int clearLiveCalls();

    @Insert("INSERT IGNORE INTO work_phone_device (device_id, online, state) VALUES (#{deviceId}, 0, '离线')")
    int ensureDevice(@Param("deviceId") String deviceId);

    @Select("SELECT device_id AS deviceId FROM work_phone_device WHERE device_id = #{deviceId} FOR UPDATE")
    String lockDevice(@Param("deviceId") String deviceId);

    @Select("SELECT device_id AS deviceId, online, ip, state, last_heartbeat AS lastHeartbeat, "
        + "battery_level AS batteryLevel, is_charging AS isCharging, pending_uploads AS pendingUploads, "
        + "connected_at AS connectedAt, updated_at AS updatedAt FROM work_phone_device WHERE device_id = #{deviceId}")
    Map<String, Object> findDevice(@Param("deviceId") String deviceId);

    @Insert("INSERT INTO work_phone_device (device_id, online, ip, state, last_heartbeat, battery_level, is_charging, "
        + "pending_uploads, connected_at) VALUES (#{deviceId}, #{online}, #{ip}, #{state}, "
        + "#{lastHeartbeat,jdbcType=TIMESTAMP}, #{batteryLevel,jdbcType=INTEGER}, #{isCharging}, #{pendingUploads}, "
        + "#{connectedAt,jdbcType=TIMESTAMP})")
    int insertDevice(Map<String, Object> row);

    @Update("UPDATE work_phone_device SET online = #{online}, ip = #{ip}, state = #{state}, "
        + "last_heartbeat = #{lastHeartbeat,jdbcType=TIMESTAMP}, battery_level = #{batteryLevel,jdbcType=INTEGER}, "
        + "is_charging = #{isCharging}, pending_uploads = #{pendingUploads}, "
        + "connected_at = #{connectedAt,jdbcType=TIMESTAMP}, updated_at = CURRENT_TIMESTAMP(6) "
        + "WHERE device_id = #{deviceId}")
    int updateDevice(Map<String, Object> row);

    @Select("SELECT device_id AS deviceId, online, ip, state, last_heartbeat AS lastHeartbeat, "
        + "battery_level AS batteryLevel, is_charging AS isCharging, pending_uploads AS pendingUploads, "
        + "connected_at AS connectedAt FROM work_phone_device ORDER BY online DESC, updated_at DESC")
    List<Map<String, Object>> listDevices();

    @Update("UPDATE work_phone_binding SET active = 0, unbound_at = CURRENT_TIMESTAMP(6) "
        + "WHERE id = #{id} AND active = 1")
    int deactivateBinding(@Param("id") long id);

    @Insert("INSERT INTO work_phone_binding (account_username, device_id, active) VALUES (#{username}, #{deviceId}, 1)")
    int insertBinding(@Param("username") String username, @Param("deviceId") String deviceId);

    @Select("SELECT id, account_username AS accountUsername, device_id AS deviceId, bound_at AS boundAt "
        + "FROM work_phone_binding WHERE account_username = #{username} AND active = 1")
    Map<String, Object> findActiveByAccount(@Param("username") String username);

    @Select("SELECT id, account_username AS accountUsername, device_id AS deviceId, bound_at AS boundAt "
        + "FROM work_phone_binding WHERE device_id = #{deviceId} AND active = 1")
    Map<String, Object> findActiveByDevice(@Param("deviceId") String deviceId);

    @Select("SELECT d.device_id AS deviceId, d.online, d.state, d.battery_level AS batteryLevel, "
        + "d.is_charging AS isCharging, d.pending_uploads AS pendingUploads, d.last_heartbeat AS lastHeartbeat, "
        + "b.account_username AS accountUsername "
        + "FROM work_phone_device d LEFT JOIN work_phone_binding b ON b.device_id = d.device_id AND b.active = 1 "
        + "ORDER BY d.online DESC, d.updated_at DESC")
    List<Map<String, Object>> listTeam();

    @Select("SELECT id, device_id AS deviceId, phone, call_type AS callType, duration_sec AS durationSec, "
        + "file_name AS fileName, file_path AS filePath, file_size AS fileSize, created_at AS createdAt "
        + "FROM work_phone_call_record WHERE device_id = #{deviceId} AND phone = #{phone} "
        + "AND call_type = #{callType} AND file_name = #{fileName}")
    Map<String, Object> findRecordByNatural(@Param("deviceId") String deviceId, @Param("phone") String phone,
                                            @Param("callType") String callType, @Param("fileName") String fileName);

    @Insert("INSERT INTO work_phone_call_record (device_id, phone, call_type, duration_sec, file_name, file_path, file_size, call_started_at) "
        + "VALUES (#{deviceId}, #{phone}, #{callType}, #{durationSec}, #{fileName}, #{filePath}, #{fileSize}, #{callStartedAt,jdbcType=TIMESTAMP})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertRecord(Map<String, Object> row);

    @Update("UPDATE work_phone_call_record SET duration_sec = #{durationSec}, file_path = #{filePath}, "
        + "file_size = #{fileSize}, call_started_at = COALESCE(call_started_at, #{callStartedAt,jdbcType=TIMESTAMP}), updated_at = CURRENT_TIMESTAMP(6) WHERE id = #{id}")
    int updateRecordFile(Map<String, Object> row);

    @Select("SELECT id, device_id AS deviceId, phone, call_type AS callType, duration_sec AS durationSec, "
        + "file_name AS fileName, file_path AS filePath, file_size AS fileSize, created_at AS createdAt "
        + "FROM work_phone_call_record WHERE id = #{id}")
    Map<String, Object> findRecord(@Param("id") long id);

    @Select("SELECT id, device_id AS deviceId, phone, call_type AS callType, duration_sec AS durationSec, "
        + "file_name AS fileName, created_at AS createdAt FROM work_phone_call_record "
        + "WHERE phone = #{phone} ORDER BY id DESC LIMIT #{limit}")
    List<Map<String, Object>> recentByPhone(@Param("phone") String phone, @Param("limit") int limit);

    @Select("SELECT id, device_id AS deviceId, phone, call_type AS callType, duration_sec AS durationSec, "
        + "file_name AS fileName, created_at AS createdAt FROM work_phone_call_record "
        + "WHERE device_id = #{deviceId} ORDER BY id DESC LIMIT 20")
    List<Map<String, Object>> recentByDevice(@Param("deviceId") String deviceId);

    @Select("SELECT r.id, r.device_id AS deviceId, r.phone, r.call_type AS callType, r.duration_sec AS durationSec, "
        + "r.file_name AS fileName, r.file_path AS filePath, r.created_at AS createdAt, r.call_started_at AS callStartedAt, "
        + "d.problem_id AS problemId, p.ticket_no AS ticketNo "
        + "FROM work_phone_call_record r "
        + "LEFT JOIN work_phone_draft d ON d.call_record_id = r.id "
        + "LEFT JOIN problem p ON p.id = d.problem_id "
        + "ORDER BY r.id DESC LIMIT 100")
    List<Map<String, Object>> recentCallLog();

    @Select("SELECT r.id, r.device_id AS deviceId, r.phone, r.call_type AS callType, r.duration_sec AS durationSec, "
        + "r.file_name AS fileName, r.file_path AS filePath, r.created_at AS createdAt, r.call_started_at AS callStartedAt, "
        + "d.problem_id AS problemId, p.ticket_no AS ticketNo "
        + "FROM work_phone_call_record r "
        + "LEFT JOIN work_phone_draft d ON d.call_record_id = r.id "
        + "LEFT JOIN problem p ON p.id = d.problem_id "
        + "WHERE EXISTS (SELECT 1 FROM work_phone_binding b WHERE b.active = 1 "
        + "AND b.account_username = #{username} AND b.device_id = r.device_id AND r.created_at >= b.bound_at) "
        + "OR EXISTS (SELECT 1 FROM work_phone_draft owned WHERE owned.call_record_id = r.id "
        + "AND owned.account_username = #{username}) "
        + "ORDER BY r.id DESC LIMIT 100")
    List<Map<String, Object>> recentCallLogForAccount(@Param("username") String username);

    @Select("SELECT id, ticket_no AS ticketNo, title, state FROM problem p "
        + "WHERE p.state NOT IN ('closed', 'cancelled', 'resolved') AND ("
        + "p.customer_id IN (SELECT id FROM customer_profile WHERE phone = #{phone}) "
        + "OR EXISTS (SELECT 1 FROM device_profile d JOIN customer_profile cp ON cp.id = d.customer_id "
        + "WHERE d.sn = p.device AND cp.phone = #{phone}) "
        + "OR EXISTS (SELECT 1 FROM phone_sn_mapping m WHERE m.phone = #{phone} AND m.sn = p.device)"
        + ") ORDER BY p.updated_at DESC LIMIT 1")
    Map<String, Object> findOpenProblemByPhone(@Param("phone") String phone);

    @Select("SELECT id, source_event_id AS sourceEventId, device_id AS deviceId, account_username AS accountUsername, "
        + "phone, call_type AS callType, title, description, status, problem_id AS problemId, "
        + "call_record_id AS callRecordId, activity_written AS activityWritten, customer_name AS customerName, "
        + "charger_sn AS chargerSn, created_at AS createdAt FROM work_phone_draft WHERE source_event_id = #{source}")
    Map<String, Object> findDraftBySource(@Param("source") String source);

    @Select("SELECT id, source_event_id AS sourceEventId, device_id AS deviceId, account_username AS accountUsername, "
        + "phone, call_type AS callType, status, problem_id AS problemId, call_record_id AS callRecordId, "
        + "activity_written AS activityWritten FROM work_phone_draft "
        + "WHERE device_id = #{deviceId} AND phone = #{phone} AND call_record_id IS NULL AND status = 'pending' "
        + "AND source_event_id LIKE 'callbridge:session:%' ORDER BY id DESC LIMIT 1")
    Map<String, Object> findOpenSessionDraft(@Param("deviceId") String deviceId, @Param("phone") String phone);

    @Select("SELECT id, source_event_id AS sourceEventId, device_id AS deviceId, account_username AS accountUsername, "
        + "phone, call_type AS callType, status, problem_id AS problemId, call_record_id AS callRecordId, "
        + "activity_written AS activityWritten FROM work_phone_draft "
        + "WHERE device_id = #{deviceId} AND phone = #{phone} AND call_record_id IS NULL AND status = 'pending' "
        + "AND source_event_id LIKE 'callbridge:session:%' "
        + "AND CAST(SUBSTRING_INDEX(source_event_id, ':', -1) AS UNSIGNED) BETWEEN #{earliest} AND #{latest} "
        + "LIMIT 2")
    List<Map<String, Object>> matchOpenSessionDraft(@Param("deviceId") String deviceId, @Param("phone") String phone,
        @Param("earliest") long earliest, @Param("latest") long latest);

    @Select("SELECT id FROM work_phone_draft WHERE device_id = #{deviceId} AND phone = #{phone} "
        + "AND created_at >= #{startedAt} ORDER BY id DESC LIMIT 1")
    Long findDraftSince(@Param("deviceId") String deviceId, @Param("phone") String phone,
                        @Param("startedAt") java.time.LocalDateTime startedAt);

    @Select("SELECT account_username FROM work_phone_draft WHERE call_record_id = #{id} "
        + "AND account_username = #{username} LIMIT 1")
    String findDraftOwner(@Param("id") long id, @Param("username") String username);

    @Insert("INSERT INTO work_phone_draft (source_event_id, device_id, account_username, phone, call_type, title, "
        + "description, status, problem_id, call_record_id, activity_written, customer_name, charger_sn) "
        + "VALUES (#{sourceEventId}, #{deviceId}, #{accountUsername,jdbcType=VARCHAR}, #{phone}, #{callType}, #{title}, "
        + "#{description}, #{status}, #{problemId,jdbcType=VARCHAR}, #{callRecordId,jdbcType=BIGINT}, #{activityWritten}, "
        + "#{customerName}, #{chargerSn,jdbcType=VARCHAR})")
    @Options(useGeneratedKeys = true, keyProperty = "id", keyColumn = "id")
    int insertDraft(Map<String, Object> row);

    @Update("UPDATE work_phone_draft SET source_event_id = #{sourceEventId}, call_type = #{callType}, "
        + "call_record_id = #{callRecordId,jdbcType=BIGINT}, status = #{status}, "
        + "problem_id = #{problemId,jdbcType=VARCHAR}, activity_written = #{activityWritten}, title = #{title}, "
        + "description = #{description}, customer_name = #{customerName}, "
        + "charger_sn = #{chargerSn,jdbcType=VARCHAR}, account_username = #{accountUsername,jdbcType=VARCHAR}, "
        + "updated_at = CURRENT_TIMESTAMP(6) WHERE id = #{id}")
    int updateDraft(Map<String, Object> row);

    @Select("SELECT d.id, d.source_event_id AS sourceEventId, d.device_id AS deviceId, d.phone, "
        + "d.call_type AS callType, d.title, d.description, d.status, d.problem_id AS problemId, "
        + "d.call_record_id AS callRecordId, d.customer_name AS customerName, d.charger_sn AS chargerSn, "
        + "d.created_at AS createdAt, p.ticket_no AS ticketNo, r.duration_sec AS durationSec, r.file_name AS fileName "
        + "FROM work_phone_draft d LEFT JOIN problem p ON p.id = d.problem_id "
        + "LEFT JOIN work_phone_call_record r ON r.id = d.call_record_id "
        + "WHERE d.account_username = #{username} "
        + "OR (#{deviceId} <> '' AND d.device_id = #{deviceId} AND d.account_username IS NULL AND d.created_at >= #{boundAt,jdbcType=TIMESTAMP}) "
        + "ORDER BY d.id DESC LIMIT 100")
    List<Map<String, Object>> listDrafts(@Param("username") String username, @Param("deviceId") String deviceId,
                                        @Param("boundAt") Object boundAt);

    @Select("SELECT device_id AS deviceId, phone, phase, direction, started_at AS startedAt "
        + "FROM work_phone_live_call WHERE device_id = #{deviceId}")
    Map<String, Object> findLive(@Param("deviceId") String deviceId);

    @Insert("INSERT INTO work_phone_live_call (device_id, phone, phase, direction, started_at) "
        + "VALUES (#{deviceId}, #{phone}, #{phase}, #{direction}, #{startedAt})")
    int insertLive(Map<String, Object> row);

    @Update("UPDATE work_phone_live_call SET phone = #{phone}, phase = #{phase}, direction = #{direction}, "
        + "started_at = #{startedAt}, updated_at = CURRENT_TIMESTAMP(6) WHERE device_id = #{deviceId}")
    int updateLive(Map<String, Object> row);

    @Delete("DELETE FROM work_phone_live_call WHERE device_id = #{deviceId}")
    int deleteLive(@Param("deviceId") String deviceId);
}
