package com.sep3.warehouse.service;

import com.sep3.warehouse.dto.order.*;
import com.sep3.warehouse.entity.*;
import com.sep3.warehouse.exception.BadRequestException;
import com.sep3.warehouse.exception.InsufficientStockException;
import com.sep3.warehouse.exception.ResourceNotFoundException;
import com.sep3.warehouse.repository.*;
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
 * Unit tests for OrderService.
 * 
 * Tests cover:
 * - Order creation with stock validation
 * - Order status transitions (state machine rules)
 * - Stock reservation and restoration on cancellation
 */
@ExtendWith(MockitoExtension.class)
class OrderServiceTest {

    @Mock
    private OrderRepository orderRepository;

    @Mock
    private OrderItemRepository orderItemRepository;

    @Mock
    private UserRepository userRepository;

    @Mock
    private ProductRepository productRepository;

    @InjectMocks
    private OrderService orderService;

    private User testCustomer;
    private Product testProduct;
    private Order testOrder;

    @BeforeEach
    void setUp() {
        testCustomer = User.builder()
                .id(1L)
                .email("customer@test.com")
                .fullName("Test Customer")
                .address("Test Address")
                .city("Test City")
                .postalCode("12345")
                .country("Denmark")
                .phone("+4512345678")
                .build();

        testProduct = Product.builder()
                .id(1L)
                .sku("PROD-001")
                .name("Test Product")
                .price(BigDecimal.valueOf(100.00))
                .quantityInStock(50)
                .minimumStockLevel(10)
                .isActive(true)
                .build();

        testOrder = Order.builder()
                .id(1L)
                .orderNumber("ORD-20241217-000001")
                .customer(testCustomer)
                .status(OrderStatus.PENDING)
                .totalAmount(BigDecimal.valueOf(200.00))
                .shippingAddress("Test Address")
                .orderItems(List.of())
                .build();
    }

    @Nested
    @DisplayName("Order Creation Tests")
    class OrderCreationTests {

        @Test
        @DisplayName("Should create order successfully when stock is sufficient")
        void createOrder_WithSufficientStock_Success() {
            // Arrange
            CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
            itemRequest.setProductId(1L);
            itemRequest.setQuantity(5);

            CreateOrderRequest request = new CreateOrderRequest();
            request.setCustomerId(1L);
            request.setItems(List.of(itemRequest));

            when(userRepository.findById(1L)).thenReturn(Optional.of(testCustomer));
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(orderRepository.getMaxOrderSequence(any())).thenReturn(0);
            when(orderRepository.save(any(Order.class))).thenAnswer(inv -> {
                Order order = inv.getArgument(0);
                order.setId(1L);
                return order;
            });
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            OrderDTO result = orderService.createOrder(request);

            // Assert
            assertNotNull(result);
            assertEquals(OrderStatus.PENDING, result.getStatus());
            verify(productRepository).save(argThat(p -> p.getQuantityInStock() == 45)); // 50 - 5
        }

        @Test
        @DisplayName("Should throw InsufficientStockException when stock is insufficient")
        void createOrder_WithInsufficientStock_ThrowsException() {
            // Arrange
            CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
            itemRequest.setProductId(1L);
            itemRequest.setQuantity(100); // More than available (50)

            CreateOrderRequest request = new CreateOrderRequest();
            request.setCustomerId(1L);
            request.setItems(List.of(itemRequest));

            when(userRepository.findById(1L)).thenReturn(Optional.of(testCustomer));
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(orderRepository.getMaxOrderSequence(any())).thenReturn(0);

            // Act & Assert
            assertThrows(InsufficientStockException.class, () -> orderService.createOrder(request));
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException for non-existent customer")
        void createOrder_WithNonExistentCustomer_ThrowsException() {
            // Arrange
            CreateOrderRequest request = new CreateOrderRequest();
            request.setCustomerId(999L);
            request.setItems(List.of());

            when(userRepository.findById(999L)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class, () -> orderService.createOrder(request));
        }
    }

    @Nested
    @DisplayName("Order Status Transition Tests")
    class StatusTransitionTests {

        @Test
        @DisplayName("PENDING -> CONFIRMED is valid transition")
        void updateStatus_PendingToConfirmed_Success() {
            // Arrange
            testOrder.setStatus(OrderStatus.PENDING);
            UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
            request.setStatus(OrderStatus.CONFIRMED);

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            OrderDTO result = orderService.updateOrderStatus(1L, request, 1L);

            // Assert
            assertEquals(OrderStatus.CONFIRMED, result.getStatus());
        }

        @Test
        @DisplayName("PENDING -> SHIPPED is invalid transition")
        void updateStatus_PendingToShipped_ThrowsException() {
            // Arrange
            testOrder.setStatus(OrderStatus.PENDING);
            UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
            request.setStatus(OrderStatus.SHIPPED);

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));

            // Act & Assert
            assertThrows(BadRequestException.class, 
                () -> orderService.updateOrderStatus(1L, request, 1L));
        }

        @Test
        @DisplayName("DELIVERED -> RETURNED is valid transition")
        void updateStatus_DeliveredToReturned_Success() {
            // Arrange
            testOrder.setStatus(OrderStatus.DELIVERED);
            UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
            request.setStatus(OrderStatus.RETURNED);

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);

            // Act
            OrderDTO result = orderService.updateOrderStatus(1L, request, 1L);

            // Assert
            assertEquals(OrderStatus.RETURNED, result.getStatus());
        }

        @Test
        @DisplayName("CANCELLED order cannot transition to any other status")
        void updateStatus_CancelledToAny_ThrowsException() {
            // Arrange
            testOrder.setStatus(OrderStatus.CANCELLED);
            UpdateOrderStatusRequest request = new UpdateOrderStatusRequest();
            request.setStatus(OrderStatus.PENDING);

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));

            // Act & Assert
            assertThrows(BadRequestException.class, 
                () -> orderService.updateOrderStatus(1L, request, 1L));
        }
    }

    @Nested
    @DisplayName("Order Cancellation Tests")
    class CancellationTests {

        @Test
        @DisplayName("Should restore stock when order is cancelled")
        void cancelOrder_RestoresStock() {
            // Arrange
            OrderItem orderItem = OrderItem.builder()
                    .id(1L)
                    .product(testProduct)
                    .quantity(10)
                    .unitPrice(BigDecimal.valueOf(100))
                    .totalPrice(BigDecimal.valueOf(1000))
                    .build();
            
            testOrder.setStatus(OrderStatus.PENDING);
            testOrder.setOrderItems(List.of(orderItem));
            orderItem.setOrder(testOrder);
            
            testProduct.setQuantityInStock(40); // After reservation

            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));
            when(orderRepository.save(any(Order.class))).thenReturn(testOrder);
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            orderService.cancelOrder(1L, "Customer request");

            // Assert
            verify(productRepository).save(argThat(p -> p.getQuantityInStock() == 50)); // 40 + 10 restored
        }

        @Test
        @DisplayName("Should not allow cancellation of shipped order")
        void cancelOrder_ShippedOrder_ThrowsException() {
            // Arrange
            testOrder.setStatus(OrderStatus.SHIPPED);
            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));

            // Act & Assert
            BadRequestException exception = assertThrows(BadRequestException.class, 
                () -> orderService.cancelOrder(1L, "Customer request"));
            
            assertTrue(exception.getMessage().contains("shipped"));
        }

        @Test
        @DisplayName("Should not allow cancellation of delivered order")
        void cancelOrder_DeliveredOrder_ThrowsException() {
            // Arrange
            testOrder.setStatus(OrderStatus.DELIVERED);
            when(orderRepository.findById(1L)).thenReturn(Optional.of(testOrder));

            // Act & Assert
            assertThrows(BadRequestException.class, 
                () -> orderService.cancelOrder(1L, "Customer request"));
        }
    }
}

