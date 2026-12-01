package com.csg.workbench.device;

import java.util.List;
import java.util.Map;
import org.apache.ibatis.annotations.Insert;
import org.apache.ibatis.annotations.Mapper;
import org.apache.ibatis.annotations.Param;
import org.apache.ibatis.annotations.Select;
import org.apache.ibatis.annotations.Update;

@Mapper
public interface DeviceMapper {
    @Select("SELECT d.sn, d.customer_id AS customerId, d.model, d.product_type AS productType, "
        + "d.manufactured_at AS manufacturedAt, d.mes_batch AS mesBatch, d.mes_test_result AS mesTestResult, "
        + "d.installed_at AS installedAt, d.warranty_status AS warrantyStatus, d.warranty_until AS warrantyUntil, "
        + "d.extended_warranty AS extendedWarranty, d.sim_expires_at AS simExpiresAt, "
        + "d.firmware_version AS firmwareVersion, d.online_status AS onlineStatus, "
        + "d.current_status AS currentStatus, d.realtime_telemetry AS realtimeTelemetry, "
        + "d.replaced_from_sn AS replacedFromSn, "
        + "c.name AS customerName, c.contact_name AS contactName, c.phone AS customerPhone, "
        + "c.project_code AS projectCode, c.project_name AS projectName, c.address AS siteAddress, "
        + "c.customer_type AS customerType, c.sla_minutes AS slaMinutes, "
        + "d.pile_brand AS pileBrand, d.assembly_part_no AS assemblyPartNo, d.sim_no AS simNo "
        + "FROM device_profile d LEFT JOIN customer_profile c ON c.id = d.customer_id "
        + "WHERE UPPER(d.sn) = UPPER(#{query}) "
        + "OR c.phone = #{query} "
        + "OR UPPER(c.project_code) = UPPER(#{query}) "
        + "OR d.sn IN (SELECT m.sn FROM phone_sn_mapping m WHERE m.phone = #{query}) "
        + "ORDER BY d.updated_at DESC LIMIT 10")
    List<Map<String, Object>> searchDevices(@Param("query") String query);

    @Select("SELECT d.sn, d.customer_id AS customerId, d.model, d.product_type AS productType, "
        + "d.manufactured_at AS manufacturedAt, d.mes_batch AS mesBatch, d.mes_test_result AS mesTestResult, "
        + "d.installed_at AS installedAt, d.warranty_status AS warrantyStatus, d.warranty_until AS warrantyUntil, "
        + "d.extended_warranty AS extendedWarranty, d.sim_expires_at AS simExpiresAt, "
        + "d.firmware_version AS firmwareVersion, d.online_status AS onlineStatus, "
        + "d.current_status AS currentStatus, d.realtime_telemetry AS realtimeTelemetry, "
        + "c.name AS customerName, c.contact_name AS contactName, c.phone AS customerPhone, "
        + "c.project_code AS projectCode, c.project_name AS projectName, c.address AS siteAddress, "
        + "c.customer_type AS customerType, c.sla_minutes AS slaMinutes, "
        + "d.pile_brand AS pileBrand, d.assembly_part_no AS assemblyPartNo, d.sim_no AS simNo "
        + "FROM device_profile d LEFT JOIN customer_profile c ON c.id = d.customer_id "
        + "WHERE d.sn = #{sn}")
    Map<String, Object> findBySn(@Param("sn") String sn);

    @Select("SELECT d.sn, d.model, d.product_type AS productType, d.online_status AS onlineStatus, "
        + "c.name AS customerName, c.customer_type AS customerType "
        + "FROM device_profile d LEFT JOIN customer_profile c ON c.id = d.customer_id "
        + "ORDER BY d.updated_at DESC LIMIT 8")
    List<Map<String, Object>> recentDevices();

    @Select("SELECT l.project_code AS projectCode, l.project_name AS projectName, l.customer_id AS customerId, "
        + "l.pile_count AS pileCount, l.region, l.note, c.name AS customerName, c.customer_type AS customerType "
        + "FROM project_ledger l LEFT JOIN customer_profile c ON c.id = l.customer_id ORDER BY l.project_code")
    List<Map<String, Object>> listProjects();

    @Select("SELECT id, name, contact_name AS contactName, phone, project_code AS projectCode, "
        + "project_name AS projectName, address, customer_type AS customerType, sla_minutes AS slaMinutes, "
        + "(SELECT COUNT(*) FROM device_profile d WHERE d.customer_id = customer_profile.id) AS pileCount, "
        + "(SELECT COUNT(*) FROM problem p WHERE p.customer_id = customer_profile.id "
        + "AND p.state NOT IN ('closed','cancelled','resolved')) AS openCount "
        + "FROM customer_profile ORDER BY id")
    List<Map<String, Object>> listCustomers();

    @Select("SELECT customer_type AS customerType, sla_minutes AS slaMinutes FROM customer_type_sla ORDER BY sla_minutes")
    List<Map<String, Object>> listCustomerSla();

    @Insert("INSERT INTO customer_profile (id, name, contact_name, phone, project_code, project_name, address, customer_type, sla_minutes) "
        + "VALUES (#{id}, #{name}, #{contactName}, #{phone}, #{projectCode}, #{projectName}, #{address}, #{customerType}, #{slaMinutes})")
    void insertCustomer(@Param("id") String id, @Param("name") String name, @Param("contactName") String contactName,
                        @Param("phone") String phone, @Param("projectCode") String projectCode,
                        @Param("projectName") String projectName, @Param("address") String address,
                        @Param("customerType") String customerType, @Param("slaMinutes") int slaMinutes);

    @Insert("INSERT INTO device_profile (sn, customer_id, model, product_type, manufactured_at, mes_batch, mes_test_result, "
        + "installed_at, warranty_status, warranty_until, extended_warranty, sim_expires_at, firmware_version) "
        + "VALUES (#{sn}, #{customerId}, #{model}, #{productType}, #{manufacturedAt}, #{mesBatch}, '出厂测试通过', "
        + "#{installedAt}, #{warrantyStatus}, #{warrantyUntil}, '无', #{simExpiresAt}, #{firmwareVersion})")
    void insertDevice(@Param("sn") String sn, @Param("customerId") String customerId, @Param("model") String model,
                      @Param("productType") String productType, @Param("manufacturedAt") String manufacturedAt,
                      @Param("mesBatch") String mesBatch, @Param("installedAt") String installedAt,
                      @Param("warrantyStatus") String warrantyStatus, @Param("warrantyUntil") String warrantyUntil,
                      @Param("simExpiresAt") String simExpiresAt, @Param("firmwareVersion") String firmwareVersion);

    @Select("SELECT id, name, contact_name AS contactName, phone, address, customer_type AS customerType, sla_minutes AS slaMinutes "
        + "FROM customer_profile WHERE id = #{id}")
    Map<String, Object> findCustomer(@Param("id") String id);

    @Update("UPDATE customer_profile SET name = #{value} WHERE id = #{id}")
    int updateCustomerName(@Param("value") String value, @Param("id") String id);

    @Update("UPDATE customer_profile SET contact_name = #{value} WHERE id = #{id}")
    int updateCustomerContactName(@Param("value") String value, @Param("id") String id);

    @Update("UPDATE customer_profile SET phone = #{value} WHERE id = #{id}")
    int updateCustomerPhone(@Param("value") String value, @Param("id") String id);

    @Update("UPDATE customer_profile SET address = #{value} WHERE id = #{id}")
    int updateCustomerAddress(@Param("value") String value, @Param("id") String id);

    @Insert("INSERT INTO profile_audit (target, target_kind, field_name, old_value, new_value, actor) "
        + "VALUES (#{target}, 'customer', #{fieldName}, #{oldValue}, #{newValue}, #{actor})")
    void insertProfileAudit(@Param("target") String target, @Param("fieldName") String fieldName,
                            @Param("oldValue") String oldValue, @Param("newValue") String newValue,
                            @Param("actor") String actor);

    @Select("SELECT id, target, target_kind AS targetKind, field_name AS fieldName, "
        + "old_value AS oldValue, new_value AS newValue, actor, changed_at AS changedAt "
        + "FROM profile_audit WHERE target = #{target} ORDER BY changed_at DESC, id DESC LIMIT 50")
    List<Map<String, Object>> listProfileAudit(@Param("target") String target);

    @Insert("INSERT INTO device_change_request (sn, request_type, current_value, proposed_value, reason, status, applicant) "
        + "VALUES (#{sn}, #{requestType}, #{currentValue}, #{proposedValue}, #{reason}, 'pending', #{applicant})")
    void insertChangeRequest(@Param("sn") String sn, @Param("requestType") String requestType,
                             @Param("currentValue") String currentValue, @Param("proposedValue") String proposedValue,
                             @Param("reason") String reason, @Param("applicant") String applicant);

    @Select("SELECT id, sn, request_type AS requestType, current_value AS currentValue, proposed_value AS proposedValue, "
        + "reason, status, applicant, created_at AS createdAt "
        + "FROM device_change_request WHERE sn = #{sn} ORDER BY created_at DESC, id DESC LIMIT 20")
    List<Map<String, Object>> listChangeRequests(@Param("sn") String sn);
}
