package com.icthh.xm.tmf.ms.loyalty.web.rest;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.icthh.xm.commons.lep.api.LepManagementService;
import com.icthh.xm.commons.permission.service.PermissionService;
import com.icthh.xm.commons.permission.service.RoleService;
import com.icthh.xm.commons.security.internal.XmAuthenticationDetails;
import com.icthh.xm.commons.tenant.TenantContextHolder;
import com.icthh.xm.commons.tenant.TenantContextUtils;
import com.icthh.xm.tmf.ms.loyalty.LoyaltyApp;
import com.icthh.xm.tmf.ms.loyalty.config.SecurityBeanOverrideConfiguration;
import io.jsonwebtoken.Jwts;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.security.authentication.TestingAuthenticationToken;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.ResultActions;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.context.WebApplicationContext;

/**
 * Calls the member endpoints over MockMvc with a regular role, so the real @PreAuthorize expressions go
 * through the xm-commons permission check. SUPER-ADMIN is granted before the resource argument is read,
 * so it would hide a broken expression.
 */
@SpringBootTest(classes = {SecurityBeanOverrideConfiguration.class, LoyaltyApp.class})
public class LoyaltyProgramMemberPermissionIntTest {

    private static final String TENANT = "XM";
    private static final String PROFILE = "TEST";
    private static final String MSISDN = "380990000000";
    private static final String MEMBERS_URL = "/tmf-api/loyaltyManagement/v1/loyaltyProgramMember";

    private static final String USER = "ROLE_USER";
    private static final String GUEST = "ROLE_GUEST";

    private static final String ROLES_YML = """
        ROLE_USER:
          description: "User"
        ROLE_GUEST:
          description: "Guest"
        """;

    private static final String PERMISSIONS_YML = """
        loyalty:
          ROLE_USER:
          - privilegeKey: "LOYALTY.MEMBER.GET_LIST"
          - privilegeKey: "LOYALTY.MEMBER.PRODUCT.GET_LIST"
          ROLE_GUEST: []
        """;

    @Autowired
    private WebApplicationContext context;

    @Autowired
    private TenantContextHolder tenantContextHolder;

    @Autowired
    private RoleService roleService;

    @Autowired
    private PermissionService permissionService;

    @Autowired
    private LepManagementService lepManagementService;

    private MockMvc mockMvc;

    @BeforeEach
    public void setup() {
        mockMvc = MockMvcBuilders.webAppContextSetup(context).build();

        TenantContextUtils.setTenant(tenantContextHolder, TENANT);
        roleService.onRefresh("/config/tenants/XM/roles.yml", ROLES_YML);
        permissionService.onRefresh("/config/tenants/XM/permissions.yml", PERMISSIONS_YML);
        // no tenant scripts, so the endpoints fall back to their Java defaults
        lepManagementService.refreshEngines(Map.of(TENANT, List.of()));
    }

    @AfterEach
    public void tearDown() {
        SecurityContextHolder.clearContext();
        tenantContextHolder.getPrivilegedContext().destroyCurrentContext();
    }

    @Test
    public void getMembersIsAllowedWithPrivilege() throws Exception {
        performAs(USER, MEMBERS_URL + "?msisdn=" + MSISDN)
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());
    }

    @Test
    public void getMembersIsForbiddenWithoutPrivilege() throws Exception {
        performAs(GUEST, MEMBERS_URL + "?msisdn=" + MSISDN)
            .andExpect(status().isForbidden());
    }

    @Test
    public void listProductsIsAllowedWithPrivilege() throws Exception {
        performAs(USER, MEMBERS_URL + "/" + MSISDN + "/loyaltyProgramProduct")
            .andExpect(status().isOk())
            .andExpect(jsonPath("$").isArray());
    }

    private ResultActions performAs(String role, String url) throws Exception {
        authenticate(role);
        return mockMvc.perform(get(url).header("profile", PROFILE));
    }

    private static void authenticate(String role) {
        // the same claims a gateway token carries, TenantInterceptor reads the tenant from them
        var claims = Jwts.claims()
            .add(Map.of("tenant", TENANT, "user_key", "user", "role_key", role))
            .build();
        var authentication = new TestingAuthenticationToken("user", null, role);
        authentication.setDetails(new XmAuthenticationDetails(claims, "127.0.0.1", null, "token"));
        SecurityContextHolder.getContext().setAuthentication(authentication);
    }
}
