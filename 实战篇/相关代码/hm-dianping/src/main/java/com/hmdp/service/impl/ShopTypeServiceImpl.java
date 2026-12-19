package com.hmdp.service.impl;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.core.util.StrUtil;
import cn.hutool.json.JSONUtil;
import com.hmdp.dto.Result;
import com.hmdp.entity.ShopType;
import com.hmdp.mapper.ShopTypeMapper;
import com.hmdp.service.IShopTypeService;
import com.baomidou.mybatisplus.extension.service.impl.ServiceImpl;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.annotation.Resource;
import java.util.List;

import static com.hmdp.utils.RedisConstants.CACHE_SHOPTYPE_LIST;

/**
 * <p>我
 *  服务实现类
 * </p>
 *
 * @author 虎哥
 * @since 2021-12-22
 */
@Service
public class ShopTypeServiceImpl extends ServiceImpl<ShopTypeMapper, ShopType> implements IShopTypeService {


    @Resource
    private StringRedisTemplate stringRedisTemplate;

    @Override
    public Result queryList() {
        String shop = stringRedisTemplate.opsForValue().get(CACHE_SHOPTYPE_LIST);
        //判断是否在Redis中
        //在，直接取出
        if(StrUtil.isNotBlank(shop)){
            return Result.ok(JSONUtil.toList(shop,ShopType.class));
        }
        //不在，查询是否在数据库中
        List<ShopType> sort = query().orderByAsc("sort").list();
        //数据库中不存在，返回报错
        if(CollUtil.isEmpty(sort)){
            return Result.fail("啥坑货数据库没有对应数据😅");
        }
        //数据库中存在，取出并存到Redis中
        stringRedisTemplate.opsForValue().set(CACHE_SHOPTYPE_LIST,JSONUtil.toJsonStr(sort));
        //放行
        return Result.ok(sort);
    }
}
