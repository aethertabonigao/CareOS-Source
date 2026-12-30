UPDATE users u SET auth_user_id=a.user_id
FROM public.careos_cloud_staff a
WHERE u.auth_user_id IS NULL AND lower(u.username)=lower(a.username) AND u.role=a.role
  AND u.username IN ('administrator','receptionist','nurse','doctor','lab','pharmacist','cashier');
