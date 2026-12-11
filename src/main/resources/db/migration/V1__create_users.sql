CREATE TABLE Users(
user_id BIGINT IDENTITY(1,1) NOT NULL,
username NVARCHAR(50) NOT NULL,
created_at DATETIME2(2) NOT NULL
     CONSTRAINT df_users_created_at DEFAULT SYSUTCDATETIME(),
	 CONSTRAINT pk_users PRIMARY KEY(user_id),
	 CONSTRAINT uq_users_username UNIQUE (username)
);