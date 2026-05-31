package edu.sustech.cs307.exception;

/**
 * 数据库引擎统一异常类（DBException）。
 * 
 * 本引擎采用“枚举工厂 + 受检异常”的错误处理模式：
 * 各模块不直接构造异常消息，而是通过 ExceptionTypes 的静态工厂方法
 * 设置具体的 error_result 描述，再包装为 DBException 向上抛出。
 * 
 *
 * <h3>异常消息格式</h3>
 * 
 * "{ExceptionTypes.name()}: {ExceptionTypes.GetErrorResult()}"
 * 例: "TABLE_DOES_NOT_EXIST: Table does not exist: emp"
 * 
 *
 * 
 * 作为 Exception 的子类，调用方必须显式 catch 或 throws 声明，
 * 适合数据库引擎中需要可靠错误传播的场景（DDL 失败、类型不匹配、I/O 错误等）。
 * 
 * * 相关：ExceptionTypes（错误类型枚举及工厂方法）
 */
public class DBException extends Exception {
    /**
     * 根据 ExceptionTypes 枚举实例构造异常。
     * 消息由枚举名 + 详细描述拼接而成。
     *
     * @param exceptionType 已设置 error_result 的异常类型枚举值
     */
    public DBException(ExceptionTypes exceptionType) {
        super(String.format(
                "%s: %s", exceptionType.name(), exceptionType.GetErrorResult()
        ));
    }
}
