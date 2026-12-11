package cs.youtrade.payment.util.heleket.dto;

import com.google.gson.JsonObject;

public record HeleketHistoryResponse(Integer state, JsonObject result) {
}
