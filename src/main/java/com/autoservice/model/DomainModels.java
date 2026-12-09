package com.autoservice.model;

import java.math.BigDecimal;
import java.nio.file.Path;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Неизменяемые модели предметной области автосервиса, отчётов, безопасности и администрирования.
 */
public final class DomainModels {

    private DomainModels() {
    }

    // -------------------------------------------------------------------------
    // Базовые сущности (10 основных сущностей автосервиса)
    // -------------------------------------------------------------------------

    public record Client(
            int clientId,
            String lastName,
            String firstName,
            String middleName,
            String phone,
            String email,
            boolean regular,
            LocalDateTime createdAt
    ) {
        public String fullName() {
            StringBuilder sb = new StringBuilder();
            if (lastName != null && !lastName.isBlank()) {
                sb.append(lastName.trim());
            }
            if (firstName != null && !firstName.isBlank()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(firstName.trim());
            }
            if (middleName != null && !middleName.isBlank()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(middleName.trim());
            }
            return sb.toString();
        }
    }

    public record DiscountCard(
            int cardId,
            int clientId,
            int cardNo,
            String cardHolder,
            BigDecimal discountPct,
            LocalDate cardStart
    ) {
    }

    public record Car(
            int carId,
            int clientId,
            String carNumber,
            String carMark,
            int manufactureYear,
            String carComment,
            int ledgerNo
    ) {
    }

    public record Worker(
            int workerId,
            String lastName,
            String firstName,
            String middleName,
            String position,
            String experience,
            boolean active,
            LocalDate hiredAt
    ) {
        public String fullName() {
            StringBuilder sb = new StringBuilder();
            if (lastName != null && !lastName.isBlank()) {
                sb.append(lastName.trim());
            }
            if (firstName != null && !firstName.isBlank()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(firstName.trim());
            }
            if (middleName != null && !middleName.isBlank()) {
                if (!sb.isEmpty()) sb.append(' ');
                sb.append(middleName.trim());
            }
            return sb.toString();
        }
    }

    public record ServiceItem(
            int serviceId,
            String serviceName,
            String serviceType,
            BigDecimal basePrice
    ) {
    }

    public record SparePart(
            int sparePartId,
            String sparePartName,
            BigDecimal unitCost,
            int stockQty
    ) {
    }

    public record ServiceOrder(
            int orderId,
            int carId,
            int workerId,
            String reason,
            LocalDateTime serviceDate,
            String defects,
            String accountNo,
            BigDecimal totalCost,
            boolean paymentState,
            LocalDateTime createdAt
    ) {
    }

    public record OrderServiceLine(
            int osId,
            int orderId,
            int serviceId,
            String serviceName,
            int quantity,
            BigDecimal unitPrice
    ) {
        public OrderServiceLine(int osId, int orderId, int serviceId, int quantity, BigDecimal unitPrice) {
            this(osId, orderId, serviceId, null, quantity, unitPrice);
        }

        public BigDecimal lineTotal() {
            return unitPrice == null ? BigDecimal.ZERO : unitPrice.multiply(BigDecimal.valueOf(quantity));
        }
    }

    public record OrderSparePartLine(
            int ospId,
            int orderId,
            int sparePartId,
            String sparePartName,
            int quantity,
            BigDecimal unitPrice
    ) {
        public OrderSparePartLine(int ospId, int orderId, int sparePartId, int quantity, BigDecimal unitPrice) {
            this(ospId, orderId, sparePartId, null, quantity, unitPrice);
        }

        public BigDecimal lineTotal() {
            return unitPrice == null ? BigDecimal.ZERO : unitPrice.multiply(BigDecimal.valueOf(quantity));
        }
    }

    public record PaymentAuditEntry(
            int auditId,
            int orderId,
            Boolean oldState,
            Boolean newState,
            String changedBy,
            LocalDateTime changedAt
    ) {
    }

    // -------------------------------------------------------------------------
    // Бизнес-отчёты (7 аналитических выборок)
    // -------------------------------------------------------------------------

    public record OrderFullView(
            int orderId,
            String accountNo,
            LocalDateTime serviceDate,
            String reason,
            String defects,
            BigDecimal totalCost,
            boolean paymentState,
            String carNumber,
            String carMark,
            int manufactureYear,
            int ledgerNo,
            int clientId,
            String clientName,
            String clientLastName,
            String clientFirstName,
            String clientMiddleName,
            String clientPhone,
            boolean regular,
            int workerId,
            String workerFio,
            String workerLastName,
            String workerFirstName,
            String workerMiddleName,
            String workerPosition,
            String workerExperience,
            Integer cardId,
            Integer cardNo,
            String cardHolder,
            BigDecimal cardDiscount,
            LocalDate cardStart
    ) {
    }

    public record OrderServiceDetailView(
            int orderId,
            String accountNo,
            LocalDateTime serviceDate,
            String carNumber,
            String carMark,
            String clientName,
            String serviceName,
            String serviceType,
            int serviceQuantity,
            BigDecimal servicePrice,
            BigDecimal lineTotal
    ) {
    }

    public record OrderPartDetailView(
            int orderId,
            String accountNo,
            LocalDateTime serviceDate,
            String carNumber,
            String carMark,
            String clientName,
            int sparePartId,
            String sparePartName,
            int quantity,
            BigDecimal partPrice,
            BigDecimal lineTotal
    ) {
    }

    public record WorkerStatsView(
            int workerId,
            String workerFio,
            String position,
            String experience,
            boolean active,
            long totalOrders,
            long paidOrders,
            long openOrders,
            BigDecimal totalRevenue
    ) {
    }

    public record UnpaidOrderView(
            int orderId,
            String accountNo,
            LocalDateTime serviceDate,
            String reason,
            BigDecimal totalCost,
            String clientName,
            String clientPhone,
            String carNumber,
            String carMark,
            String workerFio,
            int daysOverdue
    ) {
    }

    public record CarLedgerHistoryView(
            int ledgerNo,
            String carNumber,
            String carMark,
            int manufactureYear,
            String clientName,
            Integer cardNo,
            BigDecimal discountPct,
            Integer orderId,
            LocalDateTime serviceDate,
            String reason,
            String defects,
            BigDecimal totalCost,
            Boolean paymentState,
            String workerFio
    ) {
    }

    public record ClientWithCardView(
            int clientId,
            String lastName,
            String firstName,
            String middleName,
            String clientName,
            String phone,
            boolean regular,
            Integer cardId,
            Integer cardNo,
            BigDecimal discountPct,
            LocalDate cardStart,
            long carsCount
    ) {
    }

    // -------------------------------------------------------------------------
    // Безопасность, аудит, резервное копирование, мониторинг, комплексное оформление
    // -------------------------------------------------------------------------

    public record SecurityUser(
            int userId,
            String username,
            UserProfile profile,
            String dbRole,
            String fullName,
            boolean active,
            boolean isProtected,
            OffsetDateTime createdAt,
            OffsetDateTime lastLogin
    ) {
    }

    public record DmlAuditEntry(
            long eventId,
            OffsetDateTime happenedAt,
            long txid,
            String username,
            String actorRole,
            String applicationName,
            String clientAddress,
            String schemaName,
            String tableName,
            String operation,
            String oldRowJson,
            String newRowJson
    ) {
    }

    public record DdlAuditEntry(
            long eventId,
            OffsetDateTime happenedAt,
            long txid,
            String username,
            String actorRole,
            String commandTag,
            String objectType,
            String objectIdentity,
            String eventKind,
            String queryText
    ) {
    }

    public record BackupFileInfo(
            String fileName,
            Path fullPath,
            long sizeBytes,
            LocalDateTime modifiedAt,
            String sha256
    ) {
    }

    public record TableSizeInfo(
            String tableKey,
            String businessName,
            long rowCount,
            long totalBytes,
            String prettySize
    ) {
    }

    public record ActiveSessionInfo(
            int pid,
            String dbUser,
            String appUsername,
            String applicationName,
            String clientAddress,
            String state,
            OffsetDateTime backendStart,
            String queryPreview
    ) {
    }

    public record DockerContainerInfo(
            String name,
            String status,
            String ports,
            boolean running
    ) {
    }

    public record ReplicationStatusInfo(
            boolean dockerAvailable,
            boolean bothRunning,
            List<DockerContainerInfo> containers,
            String publicationSummary,
            List<String> subscriptionTables,
            String statusMessage
    ) {
    }

    public record SystemStatusInfo(
            String databaseName,
            long databaseSizeBytes,
            String databaseSizePretty,
            long dmlAuditCount,
            long ddlAuditCount,
            List<TableSizeInfo> tableSizes,
            List<ActiveSessionInfo> activeSessions,
            ReplicationStatusInfo replicationStatus
    ) {
    }

    public record ScheduleInfo(
            boolean exists,
            boolean available,
            String taskName,
            String state,
            String description,
            String daysOfWeek,
            String scheduledTime,
            String nextRunTime,
            String lastRunTime,
            String lastTaskResult,
            String statusMessage
    ) {
    }

    public record SavepointCheckoutResult(
            int orderId,
            boolean serviceAdded,
            boolean partAdded,
            boolean partRolledBackToSavepoint,
            boolean orderClosed,
            BigDecimal finalTotalCost,
            String summaryMessage
    ) {
    }
}
