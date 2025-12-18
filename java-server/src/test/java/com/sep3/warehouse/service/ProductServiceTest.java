package com.sep3.warehouse.service;

import com.sep3.warehouse.dto.product.CreateProductRequest;
import com.sep3.warehouse.dto.product.ProductDTO;
import com.sep3.warehouse.dto.product.UpdateProductRequest;
import com.sep3.warehouse.entity.Category;
import com.sep3.warehouse.entity.Product;
import com.sep3.warehouse.exception.DuplicateResourceException;
import com.sep3.warehouse.exception.ResourceNotFoundException;
import com.sep3.warehouse.repository.CategoryRepository;
import com.sep3.warehouse.repository.ProductRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

/**
 * Unit tests for ProductService.
 * 
 * Tests cover:
 * - Product creation with SKU uniqueness validation
 * - Stock update operations with boundary conditions
 * - Soft delete behavior
 */
@ExtendWith(MockitoExtension.class)
class ProductServiceTest {

    @Mock
    private ProductRepository productRepository;

    @Mock
    private CategoryRepository categoryRepository;

    @InjectMocks
    private ProductService productService;

    private Product testProduct;
    private Category testCategory;

    @BeforeEach
    void setUp() {
        testCategory = Category.builder()
                .id(1L)
                .name("Electronics")
                .build();

        testProduct = Product.builder()
                .id(1L)
                .sku("ELEC-001")
                .name("Test Product")
                .description("Test Description")
                .price(BigDecimal.valueOf(99.99))
                .costPrice(BigDecimal.valueOf(50.00))
                .quantityInStock(100)
                .minimumStockLevel(10)
                .maximumStockLevel(500)
                .isActive(true)
                .category(testCategory)
                .build();
    }

    @Nested
    @DisplayName("Product Creation Tests")
    class ProductCreationTests {

        @Test
        @DisplayName("Should create product with unique SKU")
        void createProduct_WithUniqueSku_Success() {
            // Arrange
            CreateProductRequest request = new CreateProductRequest();
            request.setSku("NEW-SKU-001");
            request.setName("New Product");
            request.setPrice(BigDecimal.valueOf(149.99));
            request.setQuantityInStock(50);

            when(productRepository.existsBySku("NEW-SKU-001")).thenReturn(false);
            when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
                Product p = inv.getArgument(0);
                p.setId(2L);
                return p;
            });

            // Act
            ProductDTO result = productService.createProduct(request);

            // Assert
            assertNotNull(result);
            assertEquals("NEW-SKU-001", result.getSku());
            assertEquals("New Product", result.getName());
        }

        @Test
        @DisplayName("Should throw DuplicateResourceException for duplicate SKU")
        void createProduct_WithDuplicateSku_ThrowsException() {
            // Arrange
            CreateProductRequest request = new CreateProductRequest();
            request.setSku("ELEC-001"); // Already exists

            when(productRepository.existsBySku("ELEC-001")).thenReturn(true);

            // Act & Assert
            DuplicateResourceException exception = assertThrows(
                DuplicateResourceException.class,
                () -> productService.createProduct(request)
            );
            assertTrue(exception.getMessage().contains("sku"));
        }

        @Test
        @DisplayName("Should associate product with category when categoryId provided")
        void createProduct_WithCategory_AssociatesCategory() {
            // Arrange
            CreateProductRequest request = new CreateProductRequest();
            request.setSku("CAT-PROD-001");
            request.setName("Categorized Product");
            request.setPrice(BigDecimal.valueOf(50.00));
            request.setQuantityInStock(20);
            request.setCategoryId(1L);

            when(productRepository.existsBySku("CAT-PROD-001")).thenReturn(false);
            when(categoryRepository.findById(1L)).thenReturn(Optional.of(testCategory));
            when(productRepository.save(any(Product.class))).thenAnswer(inv -> {
                Product p = inv.getArgument(0);
                p.setId(3L);
                return p;
            });

            // Act
            ProductDTO result = productService.createProduct(request);

            // Assert
            assertNotNull(result);
            assertEquals(1L, result.getCategoryId());
            assertEquals("Electronics", result.getCategoryName());
        }
    }

    @Nested
    @DisplayName("Stock Update Tests")
    class StockUpdateTests {

        @Test
        @DisplayName("Should increase stock quantity")
        void updateStock_PositiveChange_IncreasesStock() {
            // Arrange
            testProduct.setQuantityInStock(100);
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            ProductDTO result = productService.updateStock(1L, 50);

            // Assert
            verify(productRepository).save(argThat(p -> p.getQuantityInStock() == 150));
        }

        @Test
        @DisplayName("Should decrease stock quantity")
        void updateStock_NegativeChange_DecreasesStock() {
            // Arrange
            testProduct.setQuantityInStock(100);
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            ProductDTO result = productService.updateStock(1L, -30);

            // Assert
            verify(productRepository).save(argThat(p -> p.getQuantityInStock() == 70));
        }

        @Test
        @DisplayName("Should throw exception when stock would become negative")
        void updateStock_ResultingInNegative_ThrowsException() {
            // Arrange
            testProduct.setQuantityInStock(20);
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));

            // Act & Assert
            assertThrows(IllegalArgumentException.class, 
                () -> productService.updateStock(1L, -50));
        }

        @Test
        @DisplayName("Should allow stock to reach exactly zero")
        void updateStock_ToExactlyZero_Success() {
            // Arrange
            testProduct.setQuantityInStock(30);
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            productService.updateStock(1L, -30);

            // Assert
            verify(productRepository).save(argThat(p -> p.getQuantityInStock() == 0));
        }
    }

    @Nested
    @DisplayName("Product Deletion Tests")
    class ProductDeletionTests {

        @Test
        @DisplayName("Should soft delete product by setting isActive to false")
        void deleteProduct_SetsIsActiveToFalse() {
            // Arrange
            testProduct.setIsActive(true);
            when(productRepository.findById(1L)).thenReturn(Optional.of(testProduct));
            when(productRepository.save(any(Product.class))).thenReturn(testProduct);

            // Act
            productService.deleteProduct(1L);

            // Assert
            verify(productRepository).save(argThat(p -> !p.getIsActive()));
        }

        @Test
        @DisplayName("Should throw ResourceNotFoundException for non-existent product")
        void deleteProduct_NonExistent_ThrowsException() {
            // Arrange
            when(productRepository.findById(999L)).thenReturn(Optional.empty());

            // Act & Assert
            assertThrows(ResourceNotFoundException.class, 
                () -> productService.deleteProduct(999L));
        }
    }

    @Nested
    @DisplayName("Low Stock Detection Tests")
    class LowStockTests {

        @Test
        @DisplayName("Product is low stock when quantity equals minimum level")
        void isLowStock_AtMinimum_ReturnsTrue() {
            // Arrange
            Product product = Product.builder()
                    .quantityInStock(10)
                    .minimumStockLevel(10)
                    .build();

            // Act & Assert
            assertTrue(product.isLowStock());
        }

        @Test
        @DisplayName("Product is low stock when quantity below minimum level")
        void isLowStock_BelowMinimum_ReturnsTrue() {
            // Arrange
            Product product = Product.builder()
                    .quantityInStock(5)
                    .minimumStockLevel(10)
                    .build();

            // Act & Assert
            assertTrue(product.isLowStock());
        }

        @Test
        @DisplayName("Product is not low stock when quantity above minimum level")
        void isLowStock_AboveMinimum_ReturnsFalse() {
            // Arrange
            Product product = Product.builder()
                    .quantityInStock(50)
                    .minimumStockLevel(10)
                    .build();

            // Act & Assert
            assertFalse(product.isLowStock());
        }
    }
}

