package com.stocktruth.oms.shop;

import com.stocktruth.oms.common.BizException;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

import java.time.LocalDateTime;
import java.util.List;

@RestController
@RequestMapping("/oms")
@RequiredArgsConstructor
public class ShopController {

    private final ShopMapper shopMapper;

    @GetMapping("/shops")
    public List<Shop> list() {
        return shopMapper.selectList(new com.baomidou.mybatisplus.core.conditions.query.QueryWrapper<Shop>()
                .orderByAsc("id"));
    }

    @PostMapping("/shops")
    public Shop create(@RequestBody ShopReq req) {
        if (req.code() == null || req.code().isBlank() || req.name() == null || req.name().isBlank()
                || req.channel() == null || req.channel().isBlank()) {
            throw new BizException("OMS_SHOP_NOT_FOUND", 400, "code/name/channel 不能为空");
        }
        Shop s = new Shop();
        s.setCode(req.code());
        s.setName(req.name());
        s.setChannel(req.channel());
        s.setEnabled(1);
        s.setCreatedAt(LocalDateTime.now());
        shopMapper.insert(s);
        return s;
    }

    public record ShopReq(String code, String name, String channel) {}
}
