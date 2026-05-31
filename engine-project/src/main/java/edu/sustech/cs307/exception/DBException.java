package edu.sustech.cs307.exception;

/**
 * 数据库引擎统一异常类（DBException）。
 * <p>
 * 本引擎采用“枚举工厂 + 受检异常”的错误处理模式：
 * 各模块不直接构造异常消息，而是通过 {@link ExceptionTypes} 的静态工厂方法
 * 设置具体的 {@code error_result} 描述，再包装为 {@code DBException} 向上抛出。
 * </p>
 *
 * <h3>异常消息格式</h3>
 * <pre>
 * "{ExceptionTypes.name()}: {ExceptionTypes.GetErrorResult()}"
 * 例: "TABLE_DOES_NOT_EXIST: Table does not exist: emp"
 * </pre>
 *
 * <p>
 * 作为 {@link Exception} 的子类，调用方必须显式 catch 或 throws 声明，
 * 适合数据库引擎中需要可靠错误传播的场景（DDL 失败、类型不匹配、I/O 错误等）。
 * </p>
 *
 * @see ExceptionTypes 错误类型枚举及工厂方法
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
