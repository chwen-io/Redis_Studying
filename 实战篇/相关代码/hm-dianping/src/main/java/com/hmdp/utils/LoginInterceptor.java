package com.hmdp.utils;

import cn.hutool.core.bean.BeanUtil;
import com.hmdp.dto.UserDTO;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.web.servlet.HandlerInterceptor;

import javax.servlet.http.HttpServletRequest;
import javax.servlet.http.HttpServletResponse;
import javax.servlet.http.HttpSession;
import java.util.Map;
import java.util.concurrent.TimeUnit;

import static com.hmdp.utils.RedisConstants.LOGIN_USER_KEY;
import static com.hmdp.utils.RedisConstants.LOGIN_USER_TTL;

public class LoginInterceptor implements HandlerInterceptor {


    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
            throws Exception {
        //判断是否需要拦截(ThreadLocal中是否有这个用户)
        if(UserHolder.getUser()==null){
            response.setStatus(401);
            return false;
        }
        //放行
        return true;
    }

//    @Override
//    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler)
//            throws Exception {
//        //获取请求头的token
//        HttpSession session = request.getSession();
//        //获取用户
//        Object user = session.getAttribute("user");
//        //判断用户是否存在
//        if(user == null){
//            response.setStatus(401);
//            return false;
//        }
//        //查询到的Hash数据转换成UserDTO对象
//        //存在，保存到throadlocal
//        UserHolder.saveUser((UserDTO)user);
//        //刷新token有效期
//        //放行
//        return true;
//    }

//    @Override
//    public void afterCompletion(HttpServletRequest request, HttpServletResponse response, Object handler, Exception ex)
//            throws Exception {
//        //移除用户
//        UserHolder.removeUser();
//    }
}
