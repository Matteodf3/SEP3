package com.sep3.warehouse.integration;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sep3.warehouse.dto.order.CreateOrderItemRequest;
import com.sep3.warehouse.dto.order.CreateOrderRequest;
import com.sep3.warehouse.dto.order.UpdateOrderStatusRequest;
import com.sep3.warehouse.entity.*;
import com.sep3.warehouse.repository.*;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.security.test.context.support.WithMockUser;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.util.List;
import java.util.Set;

import static org.hamcrest.Matchers.*;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

/**
 * Integration tests for Order operations.
 * 
 * Tests the complete flow: Controller -> Service -> Repository
 * Uses H2 in-memory database for isolation.
 */
@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class OrderIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private UserRepository userRepository;

    @Autowired
    private ProductRepository productRepository;

    @Autowired
    private OrderRepository orderRepository;

    @Autowired
    private RoleRepository roleRepository;

    private User testCustomer;
    private Product testProduct;

    @BeforeEach
    void setUp() {
        // Create role if not exists
        Role customerRole = roleRepository.findByName("CUSTOMER")
                .orElseGet(() -> roleRepository.save(Role.builder().name("CUSTOMER").build()));

        // Create test customer
        testCustomer = userRepository.save(User.builder()
                .email("integration-test@example.com")
                .password("hashedpassword")
                .fullName("Integration Test Customer")
                .address("Test Street 123")
                .city("Copenhagen")
                .postalCode("1000")
                .country("Denmark")
                .phone("+4512345678")
                .isActive(true)
                .roles(Set.of(customerRole))
                .build());

        // Create test product with stock
        testProduct = productRepository.save(Product.builder()
                .sku("INT-TEST-001")
                .name("Integration Test Product")
                .price(BigDecimal.valueOf(99.99))
                .costPrice(BigDecimal.valueOf(50.00))
                .quantityInStock(100)
                .minimumStockLevel(10)
                .maximumStockLevel(500)
                .isActive(true)
                .build());
    }

    @Test
    @DisplayName("Full order lifecycle: create -> confirm -> process -> ship")
    @WithMockUser(roles = {"ADMIN"})
    void orderLifecycle_FullFlow() throws Exception {
        // Step 1: Create order
        CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
        itemRequest.setProductId(testProduct.getId());
        itemRequest.setQuantity(5);

        CreateOrderRequest createRequest = new CreateOrderRequest();
        createRequest.setCustomerId(testCustomer.getId());
        createRequest.setItems(List.of(itemRequest));

        String orderResponse = mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("PENDING"))
                .andExpect(jsonPath("$.totalAmount").value(499.95)) // 5 * 99.99
                .andReturn().getResponse().getContentAsString();

        Long orderId = objectMapper.readTree(orderResponse).get("id").asLong();

        // Verify stock was reserved
        Product updatedProduct = productRepository.findById(testProduct.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(95, updatedProduct.getQuantityInStock());

        // Step 2: Confirm order
        UpdateOrderStatusRequest confirmRequest = new UpdateOrderStatusRequest();
        confirmRequest.setStatus(OrderStatus.CONFIRMED);

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(confirmRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CONFIRMED"));

        // Step 3: Process order
        UpdateOrderStatusRequest processRequest = new UpdateOrderStatusRequest();
        processRequest.setStatus(OrderStatus.PROCESSING);

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(processRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("PROCESSING"));

        // Step 4: Ready for shipment
        UpdateOrderStatusRequest readyRequest = new UpdateOrderStatusRequest();
        readyRequest.setStatus(OrderStatus.READY_FOR_SHIPMENT);

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(readyRequest)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("READY_FOR_SHIPMENT"));
    }

    @Test
    @DisplayName("Order creation fails with insufficient stock")
    @WithMockUser(roles = {"ADMIN"})
    void createOrder_InsufficientStock_Returns400() throws Exception {
        CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
        itemRequest.setProductId(testProduct.getId());
        itemRequest.setQuantity(200); // More than available (100)

        CreateOrderRequest createRequest = new CreateOrderRequest();
        createRequest.setCustomerId(testCustomer.getId());
        createRequest.setItems(List.of(itemRequest));

        mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isBadRequest());

        // Verify stock was not changed
        Product unchangedProduct = productRepository.findById(testProduct.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(100, unchangedProduct.getQuantityInStock());
    }

    @Test
    @DisplayName("Order cancellation restores stock")
    @WithMockUser(roles = {"ADMIN"})
    void cancelOrder_RestoresStock() throws Exception {
        // Create order first
        CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
        itemRequest.setProductId(testProduct.getId());
        itemRequest.setQuantity(10);

        CreateOrderRequest createRequest = new CreateOrderRequest();
        createRequest.setCustomerId(testCustomer.getId());
        createRequest.setItems(List.of(itemRequest));

        String orderResponse = mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long orderId = objectMapper.readTree(orderResponse).get("id").asLong();

        // Verify stock was reserved (100 - 10 = 90)
        Product afterOrder = productRepository.findById(testProduct.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(90, afterOrder.getQuantityInStock());

        // Cancel order
        mockMvc.perform(delete("/api/orders/" + orderId)
                        .param("reason", "Test cancellation"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"));

        // Verify stock was restored (90 + 10 = 100)
        Product afterCancel = productRepository.findById(testProduct.getId()).orElseThrow();
        org.junit.jupiter.api.Assertions.assertEquals(100, afterCancel.getQuantityInStock());
    }

    @Test
    @DisplayName("Invalid status transition returns 400")
    @WithMockUser(roles = {"ADMIN"})
    void updateOrderStatus_InvalidTransition_Returns400() throws Exception {
        // Create order
        CreateOrderItemRequest itemRequest = new CreateOrderItemRequest();
        itemRequest.setProductId(testProduct.getId());
        itemRequest.setQuantity(1);

        CreateOrderRequest createRequest = new CreateOrderRequest();
        createRequest.setCustomerId(testCustomer.getId());
        createRequest.setItems(List.of(itemRequest));

        String orderResponse = mockMvc.perform(post("/api/orders")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(createRequest)))
                .andExpect(status().isCreated())
                .andReturn().getResponse().getContentAsString();

        Long orderId = objectMapper.readTree(orderResponse).get("id").asLong();

        // Try invalid transition: PENDING -> SHIPPED (skipping intermediate states)
        UpdateOrderStatusRequest invalidRequest = new UpdateOrderStatusRequest();
        invalidRequest.setStatus(OrderStatus.SHIPPED);

        mockMvc.perform(put("/api/orders/" + orderId + "/status")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(objectMapper.writeValueAsString(invalidRequest)))
                .andExpect(status().isBadRequest());
    }
}

