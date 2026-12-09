package com.isidrosantiago.helpdesk;

import com.jayway.jsonpath.JsonPath;
import org.springframework.test.web.servlet.ResultActions;

/** Small helpers shared by integration tests. */
public final class IntegrationTestSupport {

  private IntegrationTestSupport() {}

  public static String jsonField(ResultActions result, String field) throws Exception {
    return JsonPath.read(result.andReturn().getResponse().getContentAsString(), "$." + field);
  }
}
