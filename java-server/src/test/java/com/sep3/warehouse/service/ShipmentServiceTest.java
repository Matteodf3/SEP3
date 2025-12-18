package com.sep3.warehouse.service;

import com.sep3.warehouse.dto.shipment.ShipmentDTO;
import com.sep3.warehouse.entity.*;
import com.sep3.warehouse.exception.BadRequestException;
import com.sep3.warehouse.exception.ResourceNotFoundException;
import com.sep3.warehouse.grpc.ShipmentGrpcClient;
import com.sep3.warehouse.repository.OrderRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ShipmentService.
 * 
 * Tests cover:
 * - Shipment creation preconditions (order status validation)
 * - Order status updates based on shipment status
 * - gRPC client interaction (mocked)
 * 
 * Note: The gRPC client is mocked; these tests verify the Java-side logic,
 * not the C# microservice behavior.
 */
@ExtendWith(MockitoExtension.class)
class ShipmentServiceTest {

    @Mock
    private ShipmentGrpcClient shipmentGrpcClient;

    @Mock
    private OrderRepository orderRepository;

    @InjectMocks
    private ShipmentService shipmentService;

    private Order testOrder;
    private User testCustomer;

    @BeforeEach
    void setUp() {
        testCustomer = User.builder()
                .id(1L)
                .fullName("Test Customer")
                .email("customer@test.com")
                .build();

        Product testProduct = Product.builder()
                .id(1L)
                .name("Test Product")
                .weightKg(BigDecimal.valueOf(2.5))
                .build();

        OrderItem orderItem = OrderItem.builder()
                .id(1L)
                .product(testProduct)
                .quantity(3)
                .build();

        testOrder = Order.builder()
                .id(1L)
                .orderNumber("ORD-20241217-000001")
                .customer(testCustomer)
                .status(OrderStatus.READY_FOR_SHIPMENT)
                .shippingAddress("Test Street 123")
                .shippingCity("Copenhagen")
                .shippingPostalCode("1000")
                .shippingCountry("Denmark")
                .shippingPhone("+4512345678")
                .orderItems(List.of(orderItem))
                .build();
    }

    @Nested
    @DisplayName("Shipment Creation Tests")
    class ShipmentCreationTests {

        @Test
        @DisplayName("Should create shipment when order is READY_FOR_SHIPMENT")
        void createShipment_OrderReadyForShipment_Success() {
            // Arrange
            testOrder.setStatus(OrderStatus.READY_FOR_SHIPMENT);
            
            ShipmentDTO mockShipment = ShipmentDTO.builder()
                    .id(1L)
                    .orderId(1L)
                    .trackingNumber("TRK123456")
                    .status("PENDING")
                    .build();

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(shipmentGrpcClient.createShipment(any())).thenReturn(mockShipment);
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            ShipmentDTO result = shipmentService.createShipment(1L);

            // Assert
            assertNotNull(result);
            assertEquals("TRK123456", result.getTrackingNumber());
            verify(orderRepository).save(argThat(o -> o.getStatus() == OrderStatus.SHIPPED));
        }

        @Test
        @DisplayName("Should throw exception when order is not READY_FOR_SHIPMENT")
        void createShipment_OrderNotReady_ThrowsException() {
            // Arrange
            testOrder.setStatus(OrderStatus.PENDING);
            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));

            // Act & Assert
            BadRequestException exception = assertThrows(
                BadRequestException.class,
                () -> shipmentService.createShipment(1L)
            );
            assertTrue(exception.getMessage().contains("READY_FOR_SHIPMENT"));
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException for non-existent order")
        void createShipment_OrderNotFound_ThrowsException() {
            // Arrange
            when(orderRepository.findById(999L)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class, 
                () -> shipmentService.createShipment(999L));
        }

        @Test
        @DisplayName("Should calculate total weight from order items")
        void createShipment_CalculatesTotalWeight() {
            // Arrange
            testOrder.setStatus(OrderStatus.READY_FOR_SHIPMENT);
            
            ShipmentDTO mockShipment = ShipmentDTO.builder()
                    .id(1L)
                    .orderId(1L)
                    .status("PENDING")
                    .build();

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(shipmentGrpcClient.createShipment(any())).thenReturn(mockShipment);
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            shipmentService.createShipment(1L);

            // Assert - verify gRPC client receives correct weight (2.5kg * 3 items = 7.5kg)
            verify(shipmentGrpcClient).createShipment(argThat(req -> 
                req.getWeightKg() == 7.5
            ));
        }
    }

    @Nested
    @DisplayName("Shipment Status Update Tests")
    class ShipmentStatusUpdateTests {

        @Test
        @DisplayName("Should update order to DELIVERED when shipment is delivered")
        void updateShipmentStatus_Delivered_UpdatesOrderStatus() {
            // Arrange
            testOrder.setStatus(OrderStatus.SHIPPED);
            
            ShipmentDTO deliveredShipment = ShipmentDTO.builder()
                    .id(1L)
                    .orderId(1L)
                    .status("DELIVERED")
                    .build();

            when(shipmentGrpcClient.updateShipmentStatus(1L, "DELIVERED", "Customer Address", "Signed by customer"))
                    .thenReturn(deliveredShipment);
            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            ShipmentDTO result = shipmentService.updateShipmentStatus(1L, "DELIVERED", "Customer Address", "Signed by customer");

            // Assert
            assertEquals("DELIVERED", result.getStatus());
            verify(orderRepository).save(argThat(o -> o.getStatus() == OrderStatus.DELIVERED));
        }

        @Test
        @DisplayName("Should not update order status for non-DELIVERED shipment updates")
        void updateShipmentStatus_InTransit_DoesNotUpdateOrderStatus() {
            // Arrange
            ShipmentDTO inTransitShipment = ShipmentDTO.builder()
                    .id(1L)
                    .orderId(1L)
                    .status("IN_TRANSIT")
                    .build();

            when(shipmentGrpcClient.updateShipmentStatus(1L, "IN_TRANSIT", "Distribution Center", null))
                    .thenReturn(inTransitShipment);

            // Act
            ShipmentDTO result = shipmentService.updateShipmentStatus(1L, "IN_TRANSIT", "Distribution Center", null);

            // Assert
            assertEquals("IN_TRANSIT", result.getStatus());
            verify(orderRepository, never()).save(any());
        }
    }

    @Nested
    @DisplayName("Shipment Cancellation Tests")
    class ShipmentCancellationTests {

        @Test
        @DisplayName("Should revert order status to READY_FOR_SHIPMENT when shipment cancelled")
        void cancelShipment_RevertsOrderStatus() {
            // Arrange
            testOrder.setStatus(OrderStatus.SHIPPED);
            
            ShipmentDTO cancelledShipment = ShipmentDTO.builder()
                    .id(1L)
                    .orderId(1L)
                    .status("CANCELLED")
                    .build();

            when(shipmentGrpcClient.cancelShipment(1L, "Customer cancelled"))
                    .thenReturn(cancelledShipment);
            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            ShipmentDTO result = shipmentService.cancelShipment(1L, "Customer cancelled");

            // Assert
            assertEquals("CANCELLED", result.getStatus());
            verify(orderRepository).save(argThat(o -> o.getStatus() == OrderStatus.READY_FOR_SHIPMENT));
        }
    }
}

