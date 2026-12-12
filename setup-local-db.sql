IF DB_ID(N'ChatDB') IS NULL
BEGIN
    EXEC(N'CREATE DATABASE [ChatDB]');
END;
GO

USE [ChatDB];
GO

IF SUSER_ID(N'chat_server') IS NULL
BEGIN
    THROW 50000, 'Create the SQL Server login chat_server before running this script.', 1;
END;
GO

IF DATABASE_PRINCIPAL_ID(N'chat_server') IS NULL
BEGIN
    CREATE USER [chat_server] FOR LOGIN [chat_server];
END;
GO

IF IS_ROLEMEMBER(N'db_owner', N'chat_server') <> 1
BEGIN
    ALTER ROLE [db_owner] ADD MEMBER [chat_server];
END;
GO
